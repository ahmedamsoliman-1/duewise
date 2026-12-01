package com.duewise.app

import com.duewise.app.ui.dashboard.formatMonthlySpend
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Locale

class DashboardScreenTest {
    @Test
    fun supportedCurrencyUsesNormalCurrencyFormatting() {
        assertThat(formatMonthlySpend(12.5, "USD", Locale.US)).isEqualTo("$12.50")
    }

    @Test
    fun unsupportedCurrencyFallsBackToCodeAndAmount() {
        assertThat(formatMonthlySpend(12.5, "ZZZ", Locale.US)).isEqualTo("ZZZ 12.5")
    }
}
