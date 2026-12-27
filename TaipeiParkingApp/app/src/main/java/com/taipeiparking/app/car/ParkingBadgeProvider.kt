package com.taipeiparking.app.car

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.taipeiparking.app.model.ParkingLot
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream

/**
 * Read-only ContentProvider that dynamically renders and caches crisp color-coded
 * availability badges (green / orange / red / gray) as PNG artwork for Android Auto
 * MediaBrowserService list rows.
 *
 * Uses content:// URIs per Android Auto guidelines to avoid exceeding Binder IPC limits.
 */
class ParkingBadgeProvider : ContentProvider() {

    companion object {
        const val AUTHORITY = "com.taipeiparking.app.carbadge"
        private const val PATH_BADGE = "badge"
        private const val BADGE_SIZE_PX = 192
        private const val CACHE_DIR_NAME = "car_badges_v1"

        fun buildBadgeUri(lot: ParkingLot): Uri {
            val spec = ParkingMediaFormatter.badgeSpecFor(lot)
            return Uri.Builder()
                .scheme(ContentResolver.SCHEME_CONTENT)
                .authority(AUTHORITY)
                .appendPath(PATH_BADGE)
                .appendPath(spec.color.token)
                .appendPath(spec.pathToken)
                .build()
        }
    }

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "image/png"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") {
            throw SecurityException("Read-only badge provider")
        }
        val segments = uri.pathSegments
        if (segments.size != 3 || segments[0] != PATH_BADGE) {
            throw FileNotFoundException("Invalid badge URI: $uri")
        }
        val spec = ParkingMediaFormatter.parseBadgePath(segments[1], segments[2])
            ?: throw FileNotFoundException("Unsupported badge spec: $uri")

        val ctx = context ?: throw FileNotFoundException("Provider context unavailable")
        val dir = File(ctx.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
        val file = File(dir, "badge_${spec.color.token}_${spec.pathToken}.png")

        if (!file.exists() || file.length() == 0L) {
            renderBadgePng(spec, file)
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun renderBadgePng(spec: BadgeSpec, targetFile: File) {
        val size = BADGE_SIZE_PX
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val (bgColor, borderColor, subTextColor) = when (spec.color) {
            BadgeColor.GREEN -> Triple(
                Color.parseColor("#166534"),
                Color.parseColor("#22C55E"),
                Color.parseColor("#BBF7D0")
            )
            BadgeColor.ORANGE -> Triple(
                Color.parseColor("#9A3412"),
                Color.parseColor("#F97316"),
                Color.parseColor("#FED7AA")
            )
            BadgeColor.RED -> Triple(
                Color.parseColor("#991B1B"),
                Color.parseColor("#EF4444"),
                Color.parseColor("#FECACA")
            )
            BadgeColor.GRAY -> Triple(
                Color.parseColor("#334155"),
                Color.parseColor("#64748B"),
                Color.parseColor("#CBD5E1")
            )
        }

        val inset = 8f
        val rect = RectF(inset, inset, size - inset, size - inset)
        val radius = 34f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgColor
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(rect, radius, radius, bgPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        canvas.drawRoundRect(rect, radius, radius, borderPaint)

        val primaryTextSize = when {
            spec.primaryText.length >= 4 -> 56f
            spec.primaryText.length == 3 -> 68f
            else -> 80f
        }
        val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = primaryTextSize
        }
        val centerX = size / 2f
        val mainBaseline = size * 0.56f - (mainPaint.descent() + mainPaint.ascent()) / 2f - 10f
        canvas.drawText(spec.primaryText, centerX, mainBaseline, mainPaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = subTextColor
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 30f
        }
        canvas.drawText(spec.subText, centerX, size - 26f, subPaint)

        val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        try {
            FileOutputStream(tempFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
        } finally {
            bitmap.recycle()
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}
