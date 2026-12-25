package com.thangkieu.purrpet

import com.thangkieu.purrpet.core.LunarDate
import com.thangkieu.purrpet.core.VietLunar
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/**
 * The Vietnamese calendar (UTC+7) against dates Vietnamese sites give. It sets when Chinese New Year and Mid-Autumn come.
 */
class VietLunarTest {
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toEpochDay()
    private fun at(y: Int, m: Int, d: Int) = VietLunar.lunarOf(day(y, m, d))

    @Test fun datesVietnameseSitesGive() {
        assertEquals(LunarDate(2026, 1, 1, false), at(2026, 2, 17))   // Tết Bính Ngọ
        assertEquals(LunarDate(2026, 7, 1, false), at(2026, 8, 13))   // vov.vn: mùng 1 tháng 7 is 13/8/2026
        assertEquals(LunarDate(2026, 7, 15, false), at(2026, 8, 27))  // vov.vn: Rằm tháng 7 is 27/8/2026
        assertEquals(LunarDate(2026, 11, 6, false), at(2026, 12, 14))
        assertEquals(LunarDate(2026, 11, 14, false), at(2026, 12, 22))
        assertEquals(LunarDate(2026, 12, 29, false), at(2027, 2, 5))  // vtcnews: tháng Chạp has 29 days
        assertEquals(LunarDate(2027, 1, 1, false), at(2027, 2, 6))    // vtcnews: Tết Đinh Mùi is 6/2/2027
        assertEquals(LunarDate(2028, 5, 1, true), VietLunar.lunarOf(day(2028, 6, 23)))
    }
}
