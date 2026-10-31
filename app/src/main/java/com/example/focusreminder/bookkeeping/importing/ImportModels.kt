package com.example.focusreminder.bookkeeping.importing

enum class BillSource(val label: String) {
    WECHAT("微信"),
    ALIPAY("支付宝"),
    UNKNOWN("未知来源")
}

enum class BillFileType {
    CSV,
    XLSX,
    ZIP
}

data class ParsedBillRow(
    val occurredAt: Long,
    val type: String,
    val amountCents: Long,
    val merchant: String,
    val description: String?,
    val note: String?,
    val externalId: String?,
    val merchantOrderNo: String?,
    val accountType: String,
    val categoryName: String?,
    val isRefund: Boolean,
    val dedupKey: String,
    val rawJson: String
)

data class BillParseIssue(
    val lineNumber: Int,
    val reason: String,
    val rawLine: String
)

data class BillSkipSample(
    val lineNumber: Int,
    val reason: String,
    val rawLine: String
)

data class BillParseResult(
    val source: BillSource,
    val fileType: BillFileType,
    val fileName: String,
    val rows: List<ParsedBillRow>,
    val skippedCount: Int,
    val invalidCount: Int,
    val issues: List<BillParseIssue>,
    val skippedSamples: List<BillSkipSample> = emptyList()
)

data class ImportPreview(
    val result: BillParseResult,
    val newRows: List<ParsedBillRow>,
    val duplicateCount: Int,
    val duplicateSamples: List<ParsedBillRow>
) {
    val totalCents: Long get() = newRows.sumOf { it.amountCents }
}

data class ImportOutcome(
    val batchId: Long,
    val insertedCount: Int,
    val duplicateCount: Int,
    val skippedCount: Int,
    val invalidCount: Int,
    val expenseCents: Long,
    val incomeCents: Long
)

data class ImportBatchView(
    val id: Long,
    val fileName: String,
    val source: String,
    val importedAt: Long,
    val insertedCount: Int,
    val duplicateCount: Int,
    val skippedCount: Int,
    val invalidCount: Int,
    val undone: Boolean
)

class ImportPasswordRequiredException(message: String) : Exception(message)

class ImportPasswordWrongException(message: String) : Exception(message)

class ImportFormatException(message: String) : Exception(message)
