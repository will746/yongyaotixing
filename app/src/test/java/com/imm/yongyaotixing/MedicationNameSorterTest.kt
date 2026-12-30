package com.imm.yongyaotixing

import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.MedicationNameSorter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MedicationNameSorterTest {

    private fun med(name: String, id: String = name) = Medication(id = id, name = name)

    @Test
    fun sortDefaultMixesChinesePinyinAndEnglishAlphabetically() {
        val shuffled = listOf(
            med("Zyrtec"),
            med("999感冒灵"),
            med("缬沙坦"),
            med("呋塞米"),
            med("布洛芬"),
            med("Aspirin"),
            med("硝苯地平"),
            med("阿司匹林"),
            med("美托洛尔"),
            med("拜阿司匹灵"),
            med("氨氯地平"),
            med("钙尔奇")
        )

        val sortedNames = MedicationNameSorter.sortDefault(shuffled).map { it.name }

        assertEquals(
            listOf(
                "氨氯地平",   // anludiping
                "阿司匹林",   // asipilin
                "Aspirin",    // aspirin
                "拜阿司匹灵", // baiasipiling
                "布洛芬",     // buluofen
                "呋塞米",     // fusaimi
                "钙尔奇",     // gaierqi
                "美托洛尔",   // meituoluoer
                "硝苯地平",   // xiaobendiping
                "缬沙坦",     // xieshatan
                "Zyrtec",     // zyrtec
                "999感冒灵"   // 数字排在字母之后
            ),
            sortedNames
        )
    }

    @Test
    fun matchesQuerySupportsChineseSubstringFullPinyinAndInitials() {
        assertTrue(MedicationNameSorter.matchesQuery("氨氯地平", ""))
        assertTrue(MedicationNameSorter.matchesQuery("氨氯地平", "氨氯"))
        assertTrue(MedicationNameSorter.matchesQuery("氨氯地平", "aldp"))
        assertTrue(MedicationNameSorter.matchesQuery("氨氯地平", "ALDP"))
        assertTrue(MedicationNameSorter.matchesQuery("氨氯地平", "anlu"))
        assertTrue(MedicationNameSorter.matchesQuery("氨氯地平", "anlv"))
        assertTrue(MedicationNameSorter.matchesQuery("Aspirin 100mg", "asp"))
        assertTrue(MedicationNameSorter.matchesQuery("Aspirin 100mg", "ASPi"))
        assertTrue(MedicationNameSorter.matchesQuery("999感冒灵", "999"))
        assertTrue(MedicationNameSorter.matchesQuery("999感冒灵", "gml"))
        assertFalse(MedicationNameSorter.matchesQuery("氨氯地平", "bspl"))
        assertFalse(MedicationNameSorter.matchesQuery("氨氯地平", "阿司"))
    }
}
