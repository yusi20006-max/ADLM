package com.yousef.dlmanager.util

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

private val MONTHS = arrayOf(
    "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
    "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
)

private fun toJalali(gy: Int, gm: Int, gd: Int): IntArray {
    val gdm = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
    val gy2 = if (gm > 2) gy + 1 else gy
    var days = 355666 + 365 * gy + (gy2 + 3) / 4 - (gy2 + 99) / 100 + (gy2 + 399) / 400 + gd + gdm[gm - 1]
    var jy = -1595 + 33 * (days / 12053)
    days %= 12053
    jy += 4 * (days / 1461)
    days %= 1461
    if (days > 365) {
        jy += (days - 1) / 365
        days = (days - 1) % 365
    }
    val jm: Int
    val jd: Int
    if (days < 186) {
        jm = 1 + days / 31
        jd = 1 + days % 31
    } else {
        jm = 7 + (days - 186) / 30
        jd = 1 + (days - 186) % 30
    }
    return intArrayOf(jy, jm, jd)
}

/** مثال: ۲۵ آذر ۱۴۰۵ */
fun shamsiDate(ms: Long): String {
    val d = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
    val j = toJalali(d.year, d.monthValue, d.dayOfMonth)
    return "${j[2]} ${MONTHS[j[1] - 1]} ${j[0]}".toFa()
}

/** مثال: ۱۴۰۵/۰۹/۲۵ و در خط بعد ۱۴:۳۰:۰۵ */
fun shamsiDateTime(ms: Long): String {
    val z = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    val j = toJalali(z.year, z.monthValue, z.dayOfMonth)
    return String.format(Locale.US, "%04d/%02d/%02d\n%02d:%02d:%02d", j[0], j[1], j[2], z.hour, z.minute, z.second).toFa()
}
