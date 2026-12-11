package com.example.ui.common

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContract

/**
 * Specification for creating a document via Android Storage Access Framework (SAF)
 * with the exact MIME type and file extension required for the payload.
 */
data class TypedExportSpec(
    val fileName: String,
    val mimeType: String
)

class CreateTypedDocumentContract : ActivityResultContract<TypedExportSpec, Uri?>() {
    override fun createIntent(context: Context, input: TypedExportSpec): Intent {
        return Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(input.mimeType)
            .putExtra(Intent.EXTRA_TITLE, input.fileName)
    }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? {
        return if (resultCode == android.app.Activity.RESULT_OK) intent?.data else null
    }
}
