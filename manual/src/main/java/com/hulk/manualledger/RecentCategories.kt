package com.hulk.manualledger

/** Keep only the newest active entry per leaf, including backdated entries. */
internal fun recentCategories(
    type: ManualTransactionType,
    categories: List<LedgerCategoryEntity>,
    rows: List<ManualTransactionEntity>,
): List<LedgerCategoryEntity> {
    val leaves = CategoryTree.selectable(type, categories).associateBy { it.id }
    val latest = mutableMapOf<String, ManualTransactionEntity>()
    val order = compareByDescending<ManualTransactionEntity> { it.createdAtMs }
        .thenByDescending { it.occurredAtMs }
        .thenBy { it.categoryId }
    for (row in rows) {
        val id = row.categoryId ?: continue
        if (row.type != type || row.deletedAtMs != null || id !in leaves) continue
        val previous = latest[id]
        if (previous == null || order.compare(row, previous) < 0) latest[id] = row
    }
    return latest.values.sortedWith(order).take(6).mapNotNull { leaves[it.categoryId] }
}
