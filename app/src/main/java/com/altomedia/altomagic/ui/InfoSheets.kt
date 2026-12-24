package com.altomedia.altomagic.ui

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.altomedia.altomagic.BuildConfig
import com.altomedia.altomagic.audio.AudioEngine

/** Static legal copy. Keep the contact address out of the UI, only in the intent. */
object LegalText {

    const val PRIVACY = """PRIVACY POLICY — ALTOMAGIC
Terakhir diperbarui: 24 Desember 2026

1. Data audio
ALTOMAGIC memproses sinyal dari jack TRRS 3.5 mm (mikrofon) secara real-time di perangkat
Anda untuk menjalankan rantai efek. Audio TIDAK direkam, TIDAK disimpan, dan TIDAK dikirim
ke server mana pun.

2. Data yang disimpan di perangkat
• Preset, preset pengguna, favorit, dan pengaturan (volume, notch hum, kalibrasi) disimpan
  lokal memakai SharedPreferences.
• File .altopatch hanya dibuat bila Anda sendiri memilih menu ekspor, dan disimpan pada
  lokasi yang Anda tentukan melalui pemilih file sistem.

3. Izin aplikasi
• RECORD_AUDIO — membaca gitar dari jack 3.5 mm. Tanpa izin ini aplikasi berjalan dalam
  mode demo.
• VIBRATE — umpan balik haptic pada knob dan footswitch.
• INTERNET / ACCESS_NETWORK_STATE — pemeriksaan pembaruan aplikasi dan konten.
• FOREGROUND_SERVICE / POST_NOTIFICATIONS — hanya bila opsi audio latar belakang aktif.

4. Jaringan
Aplikasi hanya menghubungi jaringan untuk memeriksa pembaruan (OTA) dan membuka halaman
Play Store saat Anda menekan tombol rating. Tidak ada iklan, tidak ada analitik, tidak ada
pelacakan, dan tidak ada penjualan data ke pihak ketiga.

5. Akun
Aplikasi tidak membuat akun dan tidak meminta data pribadi apa pun.

6. Anak-anak
Aplikasi ditujukan untuk musisi dan pengguna umum, bukan untuk anak di bawah 13 tahun.

7. Keamanan
Semua pemrosesan audio berjalan di dalam proses aplikasi. Tidak ada rekaman yang keluar
dari perangkat.

8. Perubahan kebijakan
Kebijakan dapat diperbarui seiring fitur baru. Versi terbaru selalu disertakan di dalam
aplikasi pada menu Privacy Policy.

9. Kontak
Pertanyaan tentang privasi dapat dikirim melalui menu "Contact developer" di aplikasi.
Alamat email tidak ditampilkan di antarmuka untuk mencegah pengambilan otomatis (scraping).
"""

    const val DISCLAIMER = """DISCLAIMER — ALTOMAGIC

1. Perangkat lunak ini disediakan "sebagaimana adanya" (as is) tanpa jaminan apa pun,
   baik tersurat maupun tersirat, termasuk kelayakan untuk tujuan tertentu.

2. Risiko pendengaran
Gitar yang diproses dengan distorsi, boost, atau master volume tinggi dapat menghasilkan
tekanan suara yang berbahaya. Selalu mulai dari volume rendah, gunakan headphone dengan
level aman, dan hentikan penggunaan bila telinga terasa nyeri atau berdenging.

3. Koneksi TRRS
Kualitas sinyal input bergantung pada perangkat Android, jenis kabel/adapter TRRS, dan
impedansi pickup. Beberapa perangkat memerlukan adapter khusus atau audio interface USB OTG.
Pemetaan pin TRRS (CTIA/OMTP) dapat berbeda antar perangkat.

4. Merek
Nama modul dan tipe amp (misalnya TUBE OD, MODERN, HALL) adalah deskripsi karakter suara.
Aplikasi ini tidak berafiliasi dengan, tidak disponsori oleh, dan tidak didukung oleh
produsen perangkat keras atau merek apa pun.

5. Bukan pengganti peralatan profesional
Latensi dan perilaku audio bergantung pada perangkat. Untuk pertunjukan langsung yang
kritis, gunakan peralatan audio khusus dan lakukan uji coba terlebih dahulu.

6. Batasan tanggung jawab
Pengembang tidak bertanggung jawab atas kerusakan perangkat, kehilangan data, kerusakan
pendengaran, atau kerugian lain yang timbul dari penggunaan aplikasi ini.

7. Hak kekayaan intelektual
ALTOMAGIC, logo, dan preset yang disertakan merupakan milik ALTOMEDIA. Anda boleh
mengekspor dan mengimpor preset untuk penggunaan pribadi.
"""
}

/** About dialog: identity, version, engine and device details. */
class AboutSheet(context: Context) : Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

    init {
        setContentView(build(context) { dismiss() })
    }

    companion object {
        fun build(context: Context, onClose: () -> Unit): android.view.View = AboutBuilder(context, onClose).build()
    }
}

private class AboutBuilder(private val ctx: Context, private val onClose: () -> Unit) {

    fun build(): android.view.View {
        val column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val mark = android.widget.ImageView(ctx).apply {
            setImageResource(com.altomedia.altomagic.R.drawable.altomagic_logo)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        }
        header.addView(mark, LinearLayout.LayoutParams(UiKit.dp(ctx, 62f), UiKit.dp(ctx, 62f)))
        val titles = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(UiKit.dp(ctx, 14f), 0, 0, 0)
        }
        titles.addView(UiKit.text(ctx, "ALTOMAGIC", 24f, UiKit.TEXT, bold = true).apply { letterSpacing = 0.10f })
        titles.addView(UiKit.text(ctx, "Multi-FX processor · TRRS 3.5 mm guitar engine", 12f, UiKit.MUTED))
        header.addView(titles)
        column.addView(header)

        column.addView(
            info("Package name", "com.altomedia.altomagic"),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = UiKit.dp(ctx, 16f)
            },
        )
        column.addView(info("Versi aplikasi", "${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})"))
        column.addView(info("Waktu build", BuildConfig.BUILD_TIME))
        column.addView(info("Pengembang", BuildConfig.APP_VENDOR))
        column.addView(info("Lokasi", BuildConfig.APP_CITY))
        column.addView(info("Engine audio", "C++/NDK · Oboe low-latency · 4× oversampling"))
        column.addView(
            info(
                "Perangkat",
                "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            ),
        )
        column.addView(
            info(
                "Status engine",
                if (AudioEngine.running) {
                    "%.1f kHz · %d ms · %s".format(
                        AudioEngine.sampleRate / 1000f,
                        Math.round(AudioEngine.latencyMs),
                        if (AudioEngine.hasInput) "TRRS input" else "demo mode",
                    )
                } else {
                    "standby"
                },
            ),
        )
        column.addView(
            info("Kontak", "Gunakan menu Contact developer (alamat tidak ditampilkan)"),
        )

        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, UiKit.dp(ctx, 16f), 0, 0)
        }
        actions.addView(UiKit.button(ctx, "SALIN INFO BUILD").apply {
            setOnClickListener { AppActions.copyBuildInfo(ctx) }
        })
        actions.addView(UiKit.button(ctx, "TUTUP", primary = true).apply {
            setOnClickListener { onClose() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = UiKit.dp(ctx, 8f)
        })
        column.addView(actions)

        return UiKit.sheet(ctx, "About", UiKit.scroll(ctx, column), widthFraction = 0.66f, wrapHeight = true) { onClose() }
    }

    private fun info(label: String, value: String): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, UiKit.dp(ctx, 7f), 0, UiKit.dp(ctx, 7f))
            addView(
                UiKit.text(ctx, label, 12f, UiKit.MUTED).apply {
                    layoutParams = LinearLayout.LayoutParams(UiKit.dp(ctx, 150f), ViewGroup.LayoutParams.WRAP_CONTENT)
                },
            )
            addView(
                UiKit.text(ctx, value, 12f, UiKit.TEXT).apply {
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                },
            )
        }
}

/** Scrollable legal text (privacy policy / disclaimer). */
class LegalSheet(
    context: Context,
    private val sheetTitle: String,
    private val body: String,
) : Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen) {

    init {
        setContentView(build(context, sheetTitle, body) { dismiss() })
    }

    companion object {
        fun build(context: Context, title: String, body: String, onClose: () -> Unit): android.view.View {
            val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            column.addView(
                UiKit.text(context, body, 12f, UiKit.MUTED).apply {
                    setLineSpacing(UiKit.dp(context, 3f).toFloat(), 1f)
                },
            )
            val actions = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, UiKit.dp(context, 14f), 0, 0)
            }
            actions.addView(UiKit.button(context, "TUTUP", primary = true).apply { setOnClickListener { onClose() } })
            column.addView(actions)
            return UiKit.sheet(
                context,
                title,
                UiKit.scroll(context, column),
                widthFraction = 0.74f,
                wrapHeight = true,
            ) { onClose() }
        }
    }
}

/** Store / mail / clipboard actions used by the about section. */
object AppActions {

    private const val PACKAGE = "com.altomedia.altomagic"
    private const val CONTACT_MAIL = "altomediaindonesia@gmail.com"

    /** Opens the mail client without ever printing the address on screen. */
    fun contactDeveloper(context: Context) {
        val subject = "ALTOMAGIC ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) — dukungan pengguna"
        val body = "\n\n---\nAplikasi: ALTOMAGIC ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
            "Perangkat: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}\n"
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:")
            putExtra(Intent.EXTRA_EMAIL, arrayOf(CONTACT_MAIL))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        val resolved = intent.resolveActivity(context.packageManager)
        if (resolved == null) {
            android.widget.Toast.makeText(context, "Tidak ada aplikasi email terpasang", android.widget.Toast.LENGTH_SHORT).show()
        } else {
            context.startActivity(Intent.createChooser(intent, "Kirim email ke pengembang"))
        }
    }

    fun rateOnPlayStore(context: Context) {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$PACKAGE")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val web = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=$PACKAGE"),
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        val resolved = market.resolveActivity(context.packageManager)
        val chosen = if (resolved != null) market else web
        runCatching { context.startActivity(chosen) }
            .onFailure {
                android.widget.Toast.makeText(context, "Play Store tidak tersedia", android.widget.Toast.LENGTH_SHORT).show()
            }
    }

    fun copyBuildInfo(context: Context) {
        val text = "ALTOMAGIC ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · build ${BuildConfig.BUILD_TIME} · " +
            "com.altomedia.altomagic"
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("ALTOMAGIC build", text))
        android.widget.Toast.makeText(context, "Info build disalin", android.widget.Toast.LENGTH_SHORT).show()
    }

    fun versionLabel(): String = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
}
