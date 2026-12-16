package com.hulk.manualledger

import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import androidx.compose.ui.graphics.Color
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*

/** Pack the month and small per-day overlays once. Only the selected range is drawn. */
internal class StreetMesh(val scene: CityScene) {
    private val tiles = scene.ground.filter { it.kind == CityFaceKind.SIDEWALK }
    val rowOffset = tiles.first().corners.first().y + .44f
    private val overlays = mutableMapOf<Int, IntRange>()
    private val data: FloatBuffer
    private val groundEnd: Int
    private val shadowEnd: Int
    private val end: Int
    init {
        // Grow a primitive buffer rather than boxing every coordinate on the UI thread.
        var floats = FloatArray(65536)
        var count = 0
        fun vertex(p: ScenePoint, c: Color) {
            if (count + 7 > floats.size) floats = floats.copyOf(floats.size * 2)
            floats[count++] = p.x; floats[count++] = p.y; floats[count++] = p.z
            floats[count++] = c.red; floats[count++] = c.green
            floats[count++] = c.blue; floats[count++] = c.alpha
        }
        fun face(f: CityFace) {
            for (i in 1 until f.corners.lastIndex) {
                vertex(f.corners.first(), f.color)
                vertex(f.corners[i], f.color)
                vertex(f.corners[i + 1], f.color)
            }
        }
        fun rect(x: Float, y: Float, w: Float, h: Float, z: Float, c: Color) {
            face(CityFace(listOf(ScenePoint(x,y,z), ScenePoint(x+w,y,z),
                ScenePoint(x+w,y+h,z), ScenePoint(x,y+h,z)), c))
        }
        fun post(x: Float, y: Float, z: Float, top: Float, r: Float, color: Color) {
            val points = listOf(ScenePoint(x-r,y-r,z), ScenePoint(x+r,y-r,z),
                ScenePoint(x+r,y+r,z), ScenePoint(x-r,y+r,z))
            for (i in points.indices) {
                val a = points[i]; val b = points[(i+1)%4]
                face(CityFace(listOf(a, b, b.copy(z=top), a.copy(z=top)), color))
            }
            rect(x-r,y-r,2*r,2*r,top,color)
        }
        // An unbroken waterfront beyond the last street. No fictional buildings.
        scene.ground.filter { it.corners.all { v -> v.z >= 0f } }.forEach(::face)
        // Geometric numerals use the same ground anchors as the overview.
        val digits = listOf("abcdef", "bc", "abdeg", "abcdg", "bcfg", "acdfg", "acdefg", "abc", "abcdefg", "abcdfg")
        fun number(day: Int, x: Float, y: Float) {
            val ink = Color(0xFF3D524D)
            val label = day.toString()
            label.forEachIndexed { index, digit ->
                val left = x + (index - label.length * .5f) * .098f
                for (segment in digits[digit.digitToInt()]) {
                    val isBar = segment in "adg"
                    val xx = left + if (segment in "bc") .064f else 0f
                    val yy = y + when (segment) {
                        'a','b','f' -> -.072f
                        'd' -> .058f
                        else -> -.007f
                    }
                    rect(xx,yy,if (isBar) .078f else .014f,if (isBar) .014f else .077f,.025f,ink)
                }
            }
        }
        val curb = Color(0xFFBBAE99)
        val paving = Color(0xFFD8C9AE)
        val paint = Color(0xFFF7EACF)
        for (tile in tiles) {
            val p = tile.corners.first()
            val x = p.x; val y = p.y
            tile.day?.let { number(it, x + .68f, y + .69f) }
            for (i in 0..3) {
                val a = tile.corners[i]; val b = tile.corners[(i+1)%4]
                face(CityFace(listOf(a, b, b.copy(z=0f), a.copy(z=0f)), curb))
            }
            for (i in 1..6) {
                val d = i * .88f / 7f
                rect(x+d,y,.002f,.88f,.015f,paving)
                rect(x,y+d,.88f,.002f,.015f,paving)
            }
            for (i in 0..3) {
                rect(x+.023f+i*.018f,y+.891f,.009f,.098f,.006f,paint)
                rect(x+.891f,y+.023f+i*.018f,.098f,.009f,.006f,paint)
            }
            val bronze = Color(0xFF344954)
            val lamp = Color(0xFFFFEBAC)
            val lx = x + .105f; val ly = y + .855f
            post(lx,ly,.014f,.043f,.009f,bronze)
            post(lx,ly,.043f,.162f,.004f,bronze)
            post(lx,ly,.162f,.192f,.012f,lamp)
            post(lx,ly,.192f,.198f,.014f,bronze)
            // Flush amber reflectors along the curb.
            for (i in 0..3) rect(x+.12f+i*.21f,y+.882f,.027f,.006f,.008f,paint)
        }
        groundEnd = count / 7
        for (shadow in scene.shadows) {
            val x = shadow.corners.map { it.x }.average().toFloat()
            val y = shadow.corners.map { it.y }.average().toFloat()
            for (scale in listOf(.72f, .86f, 1f)) {
                face(shadow.copy(corners = shadow.corners.map {
                    it.copy(x = x+(it.x-x)*scale, y = y+(it.y-y)*scale)
                }, color = shadow.color.copy(alpha = .098f)))
            }
        }
        shadowEnd = count / 7
        scene.buildings.forEach(::face)
        end = count / 7
        scene.selections.forEach { (day, selection) ->
            val first = count / 7
            selection.faces.forEach(::face)
            overlays[day] = first until (count / 7)
        }
        data = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        data.put(floats, 0, count)
        data.rewind()
    }

    fun draw(day: Int) {
        data.position(0)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 28, data)
        data.position(3)
        glVertexAttribPointer(1, 4, GL_FLOAT, false, 28, data)
        glEnableVertexAttribArray(0); glEnableVertexAttribArray(1)
        glDrawArrays(GL_TRIANGLES, 0, groundEnd)
        overlays[day]?.let { glDrawArrays(GL_TRIANGLES, it.first, it.last - it.first + 1) }
        glEnable(GL_BLEND)
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        glDepthMask(false)
        glDrawArrays(GL_TRIANGLES, groundEnd, shadowEnd-groundEnd)
        glDepthMask(true)
        glDisable(GL_BLEND)
        glDrawArrays(GL_TRIANGLES, shadowEnd, end-shadowEnd)
    }
}

/** Only the UI thread issues and consumes tickets. */
internal class StreetPickGate {
    private var generation = 0L
    fun invalidate() { generation++ }
    fun begin(): Long = ++generation
    fun isCurrent(ticket: Long) = ticket == generation
}

internal class StreetFrame(
    val mesh: StreetMesh, val camera: StreetCamera,
    val dusk: Float = 0f, val highlighted: CityLayer? = null, val day: Int = 0,
)

/** Freeze the matrix at draw time so a moving camera cannot redirect a queued tap. */
internal class StreetPickFrame(val scene: CityScene, matrix: FloatArray) {
    private val vp = matrix.copyOf()

    fun pick(u: Float, v: Float): StreetHit? {
        val inverse = FloatArray(16)
        if (!Matrix.invertM(inverse, 0, vp, 0)) return null
        fun at(z: Float): ScenePoint {
            val p = FloatArray(4)
            Matrix.multiplyMV(p, 0, inverse, 0, floatArrayOf(u*2-1, 1-v*2, z, 1f), 0)
            return ScenePoint(p[0]/p[3], p[1]/p[3], p[2]/p[3])
        }
        return streetHit(at(-1f), at(1f), scene)
    }
}

internal class StreetRenderer(initial: StreetMesh, start: StreetCamera) : GLSurfaceView.Renderer {
    @Volatile var input = StreetFrame(initial, start)
    @Volatile var drawn: StreetPickFrame? = null
        private set
    private var sky = 0
    private var city = 0
    private var aspect = 1f
    private val view = FloatArray(16)
    private val projection = FloatArray(16)
    private val vp = FloatArray(16)
    private val screen = ByteBuffer.allocateDirect(24).order(ByteOrder.nativeOrder()).asFloatBuffer()
        .apply { put(floatArrayOf(-1f,-1f, 3f,-1f, -1f,3f)); rewind() }

    private fun program(vertex: String, fragment: String): Int {
        val program = glCreateProgram()
        val status = IntArray(1)
        for ((type, source) in listOf(GL_VERTEX_SHADER to vertex, GL_FRAGMENT_SHADER to fragment)) {
            val shader = glCreateShader(type)
            glShaderSource(shader, source)
            glCompileShader(shader)
            glGetShaderiv(shader, GL_COMPILE_STATUS, status, 0)
            check(status[0] == GL_TRUE) { glGetShaderInfoLog(shader) }
            glAttachShader(program, shader)
            glDeleteShader(shader)
        }
        glBindAttribLocation(program, 0, "position")
        glBindAttribLocation(program, 1, "tint")
        glLinkProgram(program)
        glGetProgramiv(program, GL_LINK_STATUS, status, 0)
        check(status[0] == GL_TRUE) { glGetProgramInfoLog(program) }
        return program
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        drawn = null
        sky = program(SKY_VERTEX, SKY_FRAGMENT)
        city = program(CITY_VERTEX, CITY_FRAGMENT)
        glDepthFunc(GL_LEQUAL)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        drawn = null
        aspect = width.toFloat() / height.coerceAtLeast(1)
        glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        val snapshot = input
        val c = snapshot.camera
        val dusk = snapshot.dusk
        val yaw = c.heading * PI.toFloat() / 180f
        val pitch = c.elevation * PI.toFloat() / 180f
        val fov = if (aspect < 1f) min(116f, c.fov / sqrt(aspect)) else c.fov
        val tangent = tan(fov * PI.toFloat() / 360f)
        glClear(GL_DEPTH_BUFFER_BIT or GL_COLOR_BUFFER_BIT)
        glDisable(GL_DEPTH_TEST)
        glUseProgram(sky)
        glUniform4f(glGetUniformLocation(sky,"lens"), yaw, pitch, tangent*aspect, tangent)
        glUniform1f(glGetUniformLocation(sky,"night"), dusk)
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, screen)
        glEnableVertexAttribArray(0)
        glDisableVertexAttribArray(1)
        glDrawArrays(GL_TRIANGLES, 0, 3)
        Matrix.perspectiveM(projection, 0, fov, aspect, .016f, 32f)
        Matrix.setLookAtM(view, 0, c.x, c.y, c.eye, c.x+cos(yaw)*cos(pitch),
            c.y+sin(yaw)*cos(pitch), c.eye+sin(pitch), 0f, 0f, 1f)
        Matrix.multiplyMM(vp, 0, projection, 0, view, 0)
        glEnable(GL_DEPTH_TEST)
        glUseProgram(city)
        glUniformMatrix4fv(glGetUniformLocation(city,"vp"), 1, false, vp, 0)
        glUniform1f(glGetUniformLocation(city,"night"), dusk)
        glUniform3f(glGetUniformLocation(city,"eye"), c.x,c.y,c.eye)
        val frame = snapshot.mesh
        val selected = frame.scene.selections[snapshot.day]?.center
        glUniform3f(glGetUniformLocation(city,"plot"), selected?.x ?: -20f, selected?.y ?: -20f, frame.rowOffset)
        val layer = snapshot.highlighted
        glUniform2f(glGetUniformLocation(city,"band"), layer?.bottom ?: -1f, layer?.top ?: -1f)
        frame.draw(snapshot.day)
        drawn = StreetPickFrame(frame.scene, vp)
    }
}

private const val SKY_VERTEX = """
attribute vec2 position;
varying vec2 uv;
void main(){ uv=position; gl_Position=vec4(position,0.,1.); }
"""
private const val SKY_FRAGMENT = """
precision highp float;
varying vec2 uv;
uniform vec4 lens;
uniform float night;
float hash(vec2 p){ return fract(sin(dot(p,vec2(41.7,289.5)))*43758.5453); }
float noise(vec2 p){
    vec2 i=floor(p), f=fract(p); f=f*f*(3.-2.*f);
    return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),mix(hash(i+vec2(0,1)),hash(i+1.),f.x),f.y);
}
void main(){
    vec2 f=vec2(cos(lens.x),sin(lens.x)), r=vec2(f.y,-f.x);
    vec3 ray=normalize(vec3(f*cos(lens.y),sin(lens.y))+uv.x*lens.z*vec3(r,0.)
        +uv.y*lens.w*vec3(-f*sin(lens.y),cos(lens.y)));
    float h=ray.z;
    vec3 horizon=mix(vec3(1.,.785,.565),vec3(.43,.36,.57),night);
    vec3 high=mix(vec3(.14,.42,.65),vec3(.018,.039,.125),night);
    vec3 col=mix(horizon,high,smoothstep(0.,.78,h));
    vec3 sun=normalize(vec3(.99,-.10,.31+night*.19));
    float dist=length(ray-sun);
    // Sample cloud sheets in world space, independent of the screen orientation.
    vec2 cloud=ray.xy*vec2(2.5,4.6)/(.35+max(h,0.));
    float vapor=noise(cloud)*.56+noise(cloud*2.4)*.29+noise(cloud*6.5)*.15;
    float coverage=smoothstep(.45,.77,vapor)*smoothstep(.07,.33,h);
    vec3 halo=mix(vec3(1.,.51,.15),vec3(.28,.54,1.),night);
    col+=halo*exp(-dist*4.5)*mix(.8,.39,night);
    vec2 axis=vec2(dot(ray.xy,vec2(-sun.y,sun.x)),h-sun.z);
    vec2 spoke=axis/max(.001,length(axis));
    float shafts=noise(spoke*10.)*.74+noise(spoke*24.)*.26;
    col+=halo*smoothstep(.44,.76,shafts)*exp(-dist*2.5)*(.25-.1*night)*smoothstep(.04,.2,h);
    float disc=1.-smoothstep(.048,.052,dist);
    col=mix(col,mix(vec3(1.,.98,.81),vec3(.86,.94,1.),night),disc);
    vec3 cloudTint=mix(vec3(1.,.82,.69),vec3(.37,.36,.64),night);
    col=mix(col,cloudTint+halo*exp(-dist*5.)*.42,coverage*.49);
    vec2 star=ray.xy/(1.+max(h,0.))*155.;
    float shine=hash(floor(star));
    col+=night*smoothstep(.24,.68,h)*step(.965,shine)*(1.-smoothstep(.012,.136,length(fract(star)-.5)))*.7;

    for(int i=0;i<3;i++){
        float j=float(i);
        float ridge=.009+(.205-j*.055)*(.4+.45*noise(ray.xy*5.+j*19.)+.15*noise(ray.xy*21.+j));
        col=mix(col,mix(vec3(.62,.57,.62),vec3(.19,.32,.42),j*.33)*(1.-night*.52),
            (1.-smoothstep(ridge-.002,ridge+.002,h))*.87);
        float haze=exp(-abs(h-ridge)*42.)*(1.-j*.35);
        col+=mix(vec3(.14,.094,.053),vec3(.032,.07,.119),night)*haze;
    }
    if(h<0.){
        vec2 water=ray.xy/(-h+.001);
        float ripple=.22+.38*noise(water*vec2(12.,48.));
        col=mix(vec3(.18,.43,.51),horizon,exp(h*12.)*.6)*(1.-night*.52);
        col+=vec3(1.,.74,.43)*pow(max(0.,dot(normalize(ray.xy),normalize(sun.xy))),100.)*ripple;
    }
    gl_FragColor=vec4(col,1.);
}
"""
private const val CITY_VERTEX = """
uniform mat4 vp;
attribute vec3 position;
attribute vec4 tint;
varying vec4 color;
varying vec3 world;
void main(){ world=position; color=tint; gl_Position=vp*vec4(position,1.); }
"""
private const val CITY_FRAGMENT = """
precision highp float;
varying vec4 color;
varying vec3 world;
uniform vec3 eye;
uniform vec3 plot;
uniform vec2 band;
uniform float night;
void main(){
    float d=distance(world,eye);
    vec3 c=color.rgb;
    vec2 cell=fract(world.xy-vec2(-.5,plot.z-.5))-.5;
    vec2 lampDelta=fract(cell-vec2(-.335,.415)+.5)-.5;
    float lampDistance=length(lampDelta);
    float selected=1.-smoothstep(.36,.45,max(abs(world.x-plot.x),abs(world.y-plot.y)));
    float border=max(abs(world.x-plot.x),abs(world.y-plot.y));
    float ring=1.-smoothstep(.003,.045,abs(border-.398));
    if(color.a<.2 && (abs(world.x)>3.65 || world.y<plot.z-.66 || world.y>1.66-plot.z)) discard;
    if(world.z>.014 && world.z<.2 && lampDistance<.021 && color.a>.99 && abs(world.z-.015)>.00001){
        vec2 target=plot.xy-eye.xy;
        vec2 lamp=world.xy-lampDelta-eye.xy;
        float along=dot(lamp,target)/max(dot(target,target),.00001);
        if(along>0. && along<1. && length(lamp-target*along)<.085) discard;
    }
    if(world.z<.021){
        float grain=fract(sin(dot(floor(world.xy*850.),vec2(12.9898,78.233)))*43758.5453);
        c+=.024*(grain-.5);
        c*=mix(vec3(1.),vec3(.23,.29,.44),night);
        // Intersect the reflected sight line with the lamp plane. Rough paving
        // spreads each reflection along the viewing direction after dusk.
        if(night>.001 && world.z<.016 && d<3.5){
            vec2 slope=(world.xy-eye.xy)/max(.04,eye.z-world.z);
            vec2 reflected=lampDelta+slope*(.177-world.z);
            reflected=fract(reflected+.5)-.5;
            vec2 axis=slope/max(.001,length(slope));
            float along=dot(axis,reflected);
            float across=dot(vec2(-axis.y,axis.x),reflected);
            float streak=exp(-abs(across)*40.-abs(along)*8.);
            float wet=.43+.57*grain;
            c+=vec3(1.,.61,.29)*night*wet*streak*(1.-smoothstep(.6,3.5,d))*.87;
            float sheen=pow(1.-clamp((eye.z-world.z)/d,0.,1.),3.);
            c+=night*vec3(.085,.12,.24)*wet*sheen;
        }
        if(world.z>.004 && world.z<.009) c+=vec3(.19,.13,.06)*night;
        c+=vec3(1.,.54,.17)*exp(-lampDistance*12.)*(.18+.8*night);
        c+=selected*vec3(.43,.23,.04)*night*exp(-length(cell)*2.);
        if(world.z>.019) c*=.95+.05*smoothstep(.28,.48,length(cell));
        c+=vec3(.34,.19,.065)*ring*night;
    } else {
        c*=mix(vec3(1.),vec3(.68,.78,1.),night);
        c*=.73+.34*smoothstep(.02,.55,world.z);
        if(world.z>.023 && world.z<.0245) c+=vec3(.54,.28,.07)*ring;
        if(world.z>.03 && lampDistance>.03){
            float rim=pow(1.-abs(dot(normalize(world.xy-eye.xy),normalize(cell+vec2(.001,.07)))),4.);
            c+=vec3(.29,.14,.045)*rim*(.65+.35*selected);
        }
        c+=vec3(.8,.43,.14)*exp(-length(vec3(lampDelta,world.z-.177))*7.)*(.22+night);
        c+=selected*vec3(.26,.14,.04)*exp(-world.z*4.)*(.4+night);
        if(lampDistance<.019 && world.z>.161 && world.z<.193) c=vec3(1.,.89,.58);
        float edge=smoothstep(.17,.26,max(abs(cell.x),abs(cell.y+.07)));
        c+=vec3(.185,.098,.04)*edge*night;

    }
    c=mix(c,mix(vec3(1.,.8,.64),vec3(.31,.32,.53),night),1.-exp(-d*d*.016));
    if(band.x>=0. && selected>.9 && world.z>.02 && lampDistance>.04){
        float z=world.z-.02;
        float distanceToEdge=min(abs(z-band.x),abs(z-band.y));
        if(z>=band.x && z<=band.y) c+=vec3(.105,.087,.065);
        c+=vec3(.58,.44,.21)*(1.-smoothstep(.001,.009,distanceToEdge));
    }
    gl_FragColor=vec4(c,color.a);
}
"""
