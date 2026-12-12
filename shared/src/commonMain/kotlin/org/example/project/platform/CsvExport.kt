package org.example.project.platform

expect val csvExportSuccessMessage: String

expect suspend fun exportCsvFile(fileName: String, csvContent: String): Boolean
