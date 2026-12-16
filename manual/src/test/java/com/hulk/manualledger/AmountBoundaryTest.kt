package com.hulk.manualledger

import org.junit.Assert.*
import org.junit.Test

class AmountBoundaryTest {
    @Test fun separateAmountsRequireAnOperator() {
        for (input in listOf("12元3", "1 USD 2", "12 34", "12\n34", "1\u00a0234",
            "1. 5", "1 .5", "3美元.5", "12$3", "1+2 3", "(1 2)")) {
            val parsed = LedgerCurrencies.parse(input, "CNY").getOrThrow()
            assertTrue(input, AmountExpression.evaluate(parsed.expression).isFailure)
        }
    }

    @Test fun currencyLabelsAroundCompleteOperandsKeepTheirMeaning() {
        for (input in listOf("$3 + $4", "3 + 4 美元", "USD ( 3.5 × 2 )", "3美元 + 4美元", "USD 8 + - 1")) {
            val parsed = LedgerCurrencies.parse(input, "CNY").getOrThrow()
            assertEquals(input, "USD", parsed.currency)
            assertEquals(input, 700L, AmountExpression.evaluate(parsed.expression).getOrThrow())
        }
    }
}
