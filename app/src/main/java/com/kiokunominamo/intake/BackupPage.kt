package com.kiokunominamo.intake

import android.content.Context
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.kiokunominamo.design.Shape
import com.kiokunominamo.design.Space
import com.kiokunominamo.design.TypeRole
import java.io.InputStream
import java.time.LocalDate
import java.time.OffsetDateTime

internal object BackupPage {
    const val MAX_BACKUP_BYTES = 20_000_000

    fun exportJson(act: MainActivity, uri: Uri) {
        Thread {
            try {
                val version = try {
                    act.packageManager.getPackageInfo(act.packageName, 0).versionName ?: ""
                } catch (e: Exception) { "" }
                val payload = act.store.backupPayload(version, OffsetDateTime.now().toString())
                val text = BackupCodec.encodeJson(payload)
                writeText(act, uri, text)
                act.runOnUiThread {
                    if (!act.isDestroyed) act.toast(L.t("backup_exported_format", payload.entries.size))
                }
            } catch (e: Exception) {
                act.runOnUiThread {
                    if (!act.isDestroyed) act.toast(L.t("backup_export_failed"))
                }
            }
        }.start()
    }

    fun exportCsv(act: MainActivity, uri: Uri) {
        Thread {
            try {
                val entries = act.store.allEntries()
                writeText(act, uri, BackupCodec.encodeCsv(entries))
                act.runOnUiThread {
                    if (!act.isDestroyed) act.toast(L.t("backup_exported_csv_format", entries.size))
                }
            } catch (e: Exception) {
                act.runOnUiThread {
                    if (!act.isDestroyed) act.toast(L.t("backup_export_failed"))
                }
            }
        }.start()
    }

    fun importJson(act: MainActivity, uri: Uri) {
        Thread {
            val raw = try {
                act.contentResolver.openInputStream(uri)?.use { readBounded(it) }
            } catch (e: Exception) { null }
            act.runOnUiThread {
                if (act.isDestroyed) return@runOnUiThread
                if (raw == null) {
                    importError(act)
                    return@runOnUiThread
                }
                when (val decoded = BackupCodec.decodeJson(raw)) {
                    BackupDecodeResult.Failure -> importError(act)
                    is BackupDecodeResult.Success -> {
                        val p = decoded.payload
                        MdDialog(act, act.c)
                            .title(L.t("backup_import_confirm_title"))
                            .body(
                                L.t(
                                    "backup_import_confirm_body",
                                    p.foods.size, p.entries.size, p.barcodes.size, p.units.size,
                                    p.templates.size, p.bodyLogs.size
                                )
                            )
                            .negative(L.t("cancel"))
                            .positive(L.t("backup_import_action"), danger = true) {
                                try {
                                    act.store.replaceAll(p)
                                    val now = LocalDate.now().toEpochDay()
                                    act.todayEpochDay = now
                                    act.selectedEpochDay = now
                                    act.aiImportSession = null
                                    act.screen = Screen.TODAY
                                    act.render(false)
                                    MdDialog(act, act.c)
                                        .title(L.t("backup_import_done_title"))
                                        .body(L.t("backup_import_done_body", p.foods.size, p.entries.size))
                                        .positive(L.t("ai_done_action"))
                                        .show()
                                } catch (e: Exception) {
                                    MdDialog(act, act.c)
                                        .title(L.t("backup_import_error_title"))
                                        .body(L.t("backup_import_failed"))
                                        .positive(L.t("ai_done_action"))
                                        .show()
                                }
                            }
                            .show()
                    }
                }
            }
        }.start()
    }

    private fun importError(act: MainActivity) {
        MdDialog(act, act.c)
            .title(L.t("backup_import_error_title"))
            .body(L.t("backup_import_invalid"))
            .positive(L.t("ai_done_action"))
            .show()
    }

    private fun readBounded(input: InputStream): String? {
        val bytes = input.readBytes()
        if (bytes.size > MAX_BACKUP_BYTES) return null
        return bytes.toString(Charsets.UTF_8)
    }

    private fun writeText(act: Context, uri: Uri, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val stream = try {
            act.contentResolver.openOutputStream(uri, "wt")
        } catch (e: Exception) {
            act.contentResolver.openOutputStream(uri, "w")
        } ?: throw IllegalStateException("Cannot open output")
        stream.use { it.write(bytes) }
    }
}

/** Settings section for permission-free JSON backup/restore and CSV analysis. */
internal fun MainActivity.backupSettingsSection(): View {
    val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    wrap.addView(m3SectionHeader(L.t("backup_section"), "", c))
    wrap.addView(
        txt(L.t("backup_hint"), TypeRole.BodySmall.size, c.onSurfaceVariant),
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) }
    )
    val card = m3Card(c.surfaceContainerLow, Shape.XL, Space.card)
    card.addView(
        m3Button(L.t("backup_export_json"), ButtonStyle.TONAL, c, R.drawable.ic_download) {
            startBackupExport()
        },
        LinearLayout.LayoutParams(MATCH, WRAP)
    )
    card.addView(
        m3Button(L.t("backup_import_json"), ButtonStyle.TONAL, c, R.drawable.ic_upload) {
            startBackupImport()
        },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
    )
    card.addView(
        m3Button(L.t("backup_export_csv"), ButtonStyle.TEXT, c, R.drawable.ic_download) {
            startCsvExport()
        },
        LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.s) }
    )
    wrap.addView(card, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(Space.m) })
    return wrap
}
