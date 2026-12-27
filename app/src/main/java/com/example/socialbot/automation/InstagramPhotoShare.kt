package com.example.socialbot.automation

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.example.socialbot.accessibility.AndroidAccessibilityAdapter.Companion.INSTAGRAM_PACKAGE

internal const val POST_CAPTION = "A little moment from today.\nMaking memories along the way."
private const val INSTAGRAM_FEED_ACTIVITY = "com.instagram.share.handleractivity.ShareHandlerActivity"

internal fun instagramFeedIntent(context: Context, photo: Uri, mimeType: String, caption: String = POST_CAPTION): Intent? {
    val intent = Intent(Intent.ACTION_SEND).apply {
        setPackage(INSTAGRAM_PACKAGE)
        type = mimeType
        clipData = ClipData.newRawUri("Photo", photo)
        putExtra(Intent.EXTRA_STREAM, photo)
        putExtra(Intent.EXTRA_TEXT, caption)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val packageManager = context.packageManager
    val targets = packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
    val feed = targets.firstOrNull { it.activityInfo.name == INSTAGRAM_FEED_ACTIVITY }
        ?: targets.singleOrNull { it.loadLabel(packageManager).toString().equals("Instagram Feed", ignoreCase = true) }
        ?: return null
    return intent.setClassName(feed.activityInfo.packageName, feed.activityInfo.name)
}
