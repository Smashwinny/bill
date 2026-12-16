package com.hulk.manualledger

/** Search the currently visible category tree, falling back to the snapshot for legacy imports. */
internal fun searchFlows(
    rows: List<ManualTransactionEntity>,
    categories: List<LedgerCategoryEntity>,
    type: ManualTransactionType?,
    query: String,
): List<ManualTransactionEntity> {
    val term = query.trim()
    if (term.isEmpty()) return if (type == null) rows else rows.filter { it.type == type }
    val paths = mutableMapOf<String, String>()
    val currencyQuery = LedgerCurrencies.parse(term, "CNY").getOrNull()
        ?.takeIf { it.expression != term && it.expression.all { c -> c.isDigit() || c == '.' || c == ',' } }
    val numeric = term.removePrefix("¥").replace(",", "")
    fun String?.matchesTerm() = this?.contains(term, ignoreCase = true) == true
    return rows.filter { row ->
        if (type != null && row.type != type) return@filter false
        val path = row.categoryId?.let { id -> paths.getOrPut(id) { CategoryTree.path(id, categories) } }
        if ((path?.takeIf { it.isNotBlank() } ?: row.category).matchesTerm() ||
            row.account.matchesTerm() || row.targetAccount.matchesTerm() || row.note.matchesTerm()) return@filter true
        val currency = row.originalCurrency ?: row.currency
        val original = row.originalAmount
        if (currency.matchesTerm() || LedgerCurrencies.names[currency].matchesTerm()) return@filter true
        if (currencyQuery != null && currency == currencyQuery.currency) {
            val value = currencyQuery.expression.replace(",", "")
            if (value.isEmpty() || (original ?: AmountExpression.format(row.amountCents)).contains(value)) return@filter true
        }
        numeric.isNotEmpty() && numeric.all { it.isDigit() || it == '.' } &&
            (AmountExpression.format(row.amountCents).contains(numeric) ||
                (!term.startsWith("¥") && original?.contains(numeric) == true))
    }
}
