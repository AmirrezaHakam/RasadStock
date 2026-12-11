package org.example.project.domain.model

data class CatalogImportRow(
    val sku: String,
    val nameFa: String,
    val unit: String,
    val minStock: Double,
    val isActive: Boolean,
    val category: String = "عمومی",
    val rowNumber: Int = 0,
    val existingItemId: String? = null,
)

data class InvalidCatalogImportRow(
    val rowNumber: Int,
    val raw: List<String>,
    val reasons: List<String>,
)

data class CatalogImportPreview(
    val validNew: List<CatalogImportRow>,
    val validUpdates: List<CatalogImportRow>,
    val invalidRows: List<InvalidCatalogImportRow>,
    val delimiter: Char,
    val headers: Map<String, String> = emptyMap(),
    val globalErrors: List<String> = emptyList(),
) {
    val totalDataRows: Int
        get() = validNew.size + validUpdates.size + invalidRows.size

    val commitRowCount: Int
        get() = validNew.size + validUpdates.size

    val canCommit: Boolean
        get() = globalErrors.isEmpty() && commitRowCount > 0
}

data class CatalogItemDraft(
    val id: String? = null,
    val sku: String = "",
    val nameFa: String = "",
    val unit: String = "",
    val minStock: Double = 0.0,
    val category: String = "عمومی",
    val isActive: Boolean = true,
)
