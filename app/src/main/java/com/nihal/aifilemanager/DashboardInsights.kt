package com.nihal.aifilemanager

data class DashboardInsights(
    val bills: List<BillInsight> = emptyList(),
    val idCards: List<IdCardInsight> = emptyList(),
    val academicDocs: List<AcademicInsight> = emptyList()
)

data class BillInsight(
    val fileName: String,
    val vendor: String,
    val amount: String,
    val date: String
)

data class IdCardInsight(
    val fileName: String,
    val title: String,
    val docNumber: String,
    val holderName: String
)

data class AcademicInsight(
    val fileName: String,
    val subject: String,
    val topic: String
)
