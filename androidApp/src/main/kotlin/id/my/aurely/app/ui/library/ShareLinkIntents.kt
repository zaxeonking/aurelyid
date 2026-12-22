package id.my.aurely.app.ui.library

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import id.my.aurely.app.R

internal fun sendLinkText(
    context: Context,
    text: String,
) {
    val send =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
    runCatching {
        context.startActivity(
            Intent.createChooser(send, context.getString(R.string.sharelink_chooser)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

internal fun sendLinkWhatsApp(
    context: Context,
    text: String,
) {
    for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
        val send =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                setPackage(pkg)
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        try {
            context.startActivity(send)
            return
        } catch (_: ActivityNotFoundException) {
        }
    }
    sendLinkText(context, text)
}

internal fun sendLinkSms(
    context: Context,
    text: String,
) {
    val sms =
        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).apply {
            putExtra("sms_body", text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    try {
        context.startActivity(sms)
    } catch (_: ActivityNotFoundException) {
        sendLinkText(context, text)
    }
}

internal fun copyLink(
    context: Context,
    url: String,
) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Aurely", url))
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.sharelink_copied, Toast.LENGTH_SHORT).show()
}

internal fun clipboardText(context: Context): String? {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val item = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0) ?: return null
    return item.coerceToText(context)?.toString()?.takeIf { it.isNotBlank() }
}

internal fun sendLinkToPackage(
    context: Context,
    text: String,
    packageName: String,
) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        setPackage(packageName)
        putExtra(Intent.EXTRA_TEXT, text)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(send)
    } catch (_: ActivityNotFoundException) {
        sendLinkText(context, text)
    } catch (_: SecurityException) {
        sendLinkText(context, text)
    }
}

internal fun sendLinkTelegram(context: Context, text: String) =
    sendLinkToPackage(context, text, "org.telegram.messenger")

internal fun sendLinkDiscord(context: Context, text: String) =
    sendLinkToPackage(context, text, "com.discord")

internal fun sendLinkMessenger(context: Context, text: String) =
    sendLinkToPackage(context, text, "com.facebook.orca")

internal fun sendLinkGmail(context: Context, text: String) =
    sendLinkToPackage(context, text, "com.google.android.gm")
