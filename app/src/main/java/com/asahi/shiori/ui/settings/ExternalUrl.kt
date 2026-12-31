package com.asahi.shiori.ui.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.asahi.shiori.R

fun openExternalUrl(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        if (intent.resolveActivity(context.packageManager) != null) {
            ContextCompat.startActivity(context, intent, null)
        } else {
            Toast.makeText(context, R.string.tip_intent_resolve_failed, Toast.LENGTH_SHORT).show()
        }
    }.onFailure {
        Toast.makeText(context, R.string.tip_intent_resolve_failed, Toast.LENGTH_SHORT).show()
    }
}
