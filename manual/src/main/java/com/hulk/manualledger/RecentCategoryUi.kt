package com.hulk.manualledger

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun RecentCategoryRow(
    nodes: List<LedgerCategoryEntity>,
    categories: List<LedgerCategoryEntity>,
    selectedId: String?,
    onSelect: (String) -> Unit,
) {
    if (nodes.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("recent-categories"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(nodes, key = { it.id }) { node ->
            val selected = selectedId == node.id
            val parent = remember(node.parentId, categories) {
                CategoryTree.path(node.parentId, categories).ifBlank { "一级分类" }
            }
            Surface(
                selected = selected,
                onClick = { onSelect(node.id) },
                modifier = Modifier.testTag("recent-category-${node.id}").widthIn(min = 84.dp, max = 182.dp),
                shape = RoundedCornerShape(14.dp),
                color = if (selected) colors.primaryContainer else colors.surfaceVariant.copy(alpha = .35f),
                contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
                border = BorderStroke(if (selected) 1.dp else .5.dp,
                    if (selected) colors.primary else colors.outlineVariant),
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(node.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(parent, style = MaterialTheme.typography.labelSmall,
                        color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
