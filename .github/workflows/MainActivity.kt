package com.prowindoor.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

// ===================================================================================
// ÇEKİRDEK (saf Kotlin - Android/Compose bağımlılığı yok)
// Doğrama modeli, bölme ağacı, hedef göz bulma, ölçü, hesap ve kayıt biçimi
// ===================================================================================

object Olcu {
    const val KASA = 70            // kasa profil genişliği (mm)
    const val KAYIT = 80           // orta kayıt genişliği (mm)
    const val KANAT = 62           // kanat profil genişliği (mm)
    const val CAM_BINDIRME = 14    // camın kanat profiline binmesi (mm)
    const val SABIT_CAM_PAY = 22   // sabit camda profil payı (mm)
    const val SURME_BINDIRME = 40  // sürme kanatların birbirine binmesi (mm)
    const val MIN_GOZ = 200        // en küçük göz ölçüsü (mm)
    const val MIN_GEN = 350
    const val MAX_GEN = 6500
    const val MIN_YUK = 350
    const val MAX_YUK = 4200
}

enum class Sistem(val ad: String, val aciklama: String, val genVarsayilan: Int, val yukVarsayilan: Int) {
    ACILIR("Açılır Sistem", "70'lik / 80'lik seri pencere ve balkon kapısı", 1400, 1200),
    SURME("Sürme Sistem", "2'li, 3'lü, 4'lü sürme pencere ve kapı", 2400, 2100)
}

enum class Renk(val ad: String) {
    BEYAZ("Beyaz"),
    ANTRASIT("Antrasit"),
    ALTIN_MESE("Altın Meşe"),
    VIZON("Vizon")
}

enum class Dolgu(val ad: String) {
    SABIT("Sabit Cam"),
    SOL_ACILIR("Sol Açılır"),
    SAG_ACILIR("Sağ Açılır"),
    VASISTAS("Vasistas"),
    SOL_CIFT("Sol Çift Açılım"),
    SAG_CIFT("Sağ Çift Açılım"),
    SURME2("2'li Sürme"),
    SURME3("3'lü Sürme"),
    SURME4("4'lü Sürme"),
    PANEL("Lambri Panel")
}

fun Dolgu.surmeAdedi(): Int = when (this) {
    Dolgu.SURME2 -> 2
    Dolgu.SURME3 -> 3
    Dolgu.SURME4 -> 4
    else -> 0
}

/** true: menteşe solda, false: menteşe sağda, null: yana açılmaz.
 *  solMentese=true iken "Sol" kanatların menteşesi solda çizilir (standart). */
fun Dolgu.menteseSolda(solMentese: Boolean): Boolean? = when (this) {
    Dolgu.SOL_ACILIR, Dolgu.SOL_CIFT -> solMentese
    Dolgu.SAG_ACILIR, Dolgu.SAG_CIFT -> !solMentese
    else -> null
}

fun Dolgu.vasistasli(): Boolean =
    this == Dolgu.VASISTAS || this == Dolgu.SOL_CIFT || this == Dolgu.SAG_CIFT

fun varsayilanDolgu(sistem: Sistem): Dolgu =
    if (sistem == Sistem.SURME) Dolgu.SURME2 else Dolgu.SABIT

// ------------------------------ Bölme ağacı ------------------------------------

sealed class Node
data class Leaf(val id: Int, val dolgu: Dolgu) : Node()

/** dikey=true: dikey kayıt (sol|sağ). ilk: bölgenin sol/üst kenarından kayıt ORTASINA mm. */
data class Split(val dikey: Boolean, val ilk: Int, val a: Node, val b: Node) : Node()

data class MmRect(val x: Int, val y: Int, val w: Int, val h: Int) {
    val sag: Int get() = x + w
    val alt: Int get() = y + h
}

data class YaprakKutu(val id: Int, val dolgu: Dolgu, val r: MmRect)
data class KayitKutu(val dikey: Boolean, val r: MmRect)

fun cocuklar(s: Split, r: MmRect): Pair<MmRect, MmRect> {
    val m = Olcu.KAYIT / 2
    return if (s.dikey) {
        MmRect(r.x, r.y, s.ilk - m, r.h) to MmRect(r.x + s.ilk + m, r.y, r.w - s.ilk - m, r.h)
    } else {
        MmRect(r.x, r.y, r.w, s.ilk - m) to MmRect(r.x, r.y + s.ilk + m, r.w, r.h - s.ilk - m)
    }
}

/** Bir düğümün verilen eksendeki (dikey=true: genişlik) mümkün olan en küçük ölçüsü. */
fun enAz(n: Node, dikey: Boolean): Int = when (n) {
    is Leaf -> Olcu.MIN_GOZ
    is Split ->
        if (n.dikey == dikey) enAz(n.a, dikey) + Olcu.KAYIT + enAz(n.b, dikey)
        else maxOf(enAz(n.a, dikey), enAz(n.b, dikey))
}

fun yapraklar(n: Node, r: MmRect, out: MutableList<YaprakKutu> = mutableListOf()): MutableList<YaprakKutu> {
    when (n) {
        is Leaf -> out.add(YaprakKutu(n.id, n.dolgu, r))
        is Split -> {
            val (ra, rb) = cocuklar(n, r)
            yapraklar(n.a, ra, out)
            yapraklar(n.b, rb, out)
        }
    }
    return out
}

fun kayitlar(n: Node, r: MmRect, out: MutableList<KayitKutu> = mutableListOf()): MutableList<KayitKutu> {
    if (n is Split) {
        val m = Olcu.KAYIT / 2
        val band = if (n.dikey) MmRect(r.x + n.ilk - m, r.y, Olcu.KAYIT, r.h)
        else MmRect(r.x, r.y + n.ilk - m, r.w, Olcu.KAYIT)
        out.add(KayitKutu(n.dikey, band))
        val (ra, rb) = cocuklar(n, r)
        kayitlar(n.a, ra, out)
        kayitlar(n.b, rb, out)
    }
    return out
}

/** (x, y) noktası (mm, kasa dış köşesine göre) hangi gözün içinde? Kayıt bandı ortasından bölünür. */
fun yaprakBul(n: Node, r: MmRect, x: Float, y: Float): Int = when (n) {
    is Leaf -> n.id
    is Split -> {
        val (ra, rb) = cocuklar(n, r)
        val sinir = (if (n.dikey) r.x else r.y) + n.ilk
        val ilkTaraf = if (n.dikey) x < sinir else y < sinir
        if (ilkTaraf) yaprakBul(n.a, ra, x, y) else yaprakBul(n.b, rb, x, y)
    }
}

fun icerir(n: Node, id: Int): Boolean = when (n) {
    is Leaf -> n.id == id
    is Split -> icerir(n.a, id) || icerir(n.b, id)
}

fun enBuyukId(n: Node): Int = when (n) {
    is Leaf -> n.id
    is Split -> maxOf(enBuyukId(n.a), enBuyukId(n.b))
}

/** Gözü ikiye böler. Sol/üst göz eski id ve dolguyu korur, sağ/alt göz yeniId ile bos dolguyu alır. */
fun bol(n: Node, r: MmRect, id: Int, dikey: Boolean, yeniId: Int, bos: Dolgu): Node? = when (n) {
    is Leaf -> {
        if (n.id != id) {
            null
        } else {
            val boyut = if (dikey) r.w else r.h
            if (boyut < 2 * Olcu.MIN_GOZ + Olcu.KAYIT) {
                null
            } else {
                val goz = (boyut - Olcu.KAYIT) / 2
                Split(dikey, goz + Olcu.KAYIT / 2, n, Leaf(yeniId, bos))
            }
        }
    }
    is Split -> {
        val (ra, rb) = cocuklar(n, r)
        val a = bol(n.a, ra, id, dikey, yeniId, bos)
        if (a != null) {
            n.copy(a = a)
        } else {
            val b = bol(n.b, rb, id, dikey, yeniId, bos)
            if (b != null) n.copy(b = b) else null
        }
    }
}

/** Seçili gözü, doğrudan bağlı olduğu kayıtla birleştirir (kardeş göz silinir). */
fun kayitSil(n: Node, id: Int): Node? = when (n) {
    is Leaf -> null
    is Split -> {
        val a = n.a
        val b = n.b
        if (a is Leaf && a.id == id) {
            a
        } else if (b is Leaf && b.id == id) {
            b
        } else {
            val ya = kayitSil(a, id)
            if (ya != null) {
                n.copy(a = ya)
            } else {
                val yb = kayitSil(b, id)
                if (yb != null) n.copy(b = yb) else null
            }
        }
    }
}

fun dolguAta(n: Node, id: Int, d: Dolgu): Node = when (n) {
    is Leaf -> if (n.id == id) n.copy(dolgu = d) else n
    is Split -> n.copy(a = dolguAta(n.a, id, d), b = dolguAta(n.b, id, d))
}

/** Toplam ölçü değişince gözleri orantılı yeniden ölçekler (alt gözlerin en küçük ölçüleri korunur). */
fun olcekle(n: Node, eskiW: Int, eskiH: Int, yeniW: Int, yeniH: Int): Node = when (n) {
    is Leaf -> n
    is Split -> {
        val m = Olcu.KAYIT / 2
        val eskiBoy = if (n.dikey) eskiW else eskiH
        val yeniBoy = if (n.dikey) yeniW else yeniH
        val ham = (n.ilk.toLong() * yeniBoy / maxOf(eskiBoy, 1)).toInt()
        val lo = enAz(n.a, n.dikey) + m
        val hi = yeniBoy - m - enAz(n.b, n.dikey)
        val ilk = if (hi >= lo) ham.coerceIn(lo, hi) else maxOf(lo, ham)
        val yeni = n.copy(ilk = ilk)
        val (eA, eB) = cocuklar(n, MmRect(0, 0, eskiW, eskiH))
        val (yA, yB) = cocuklar(yeni, MmRect(0, 0, yeniW, yeniH))
        yeni.copy(
            a = olcekle(n.a, eA.w, eA.h, yA.w, yA.h),
            b = olcekle(n.b, eB.w, eB.h, yB.w, yB.h)
        )
    }
}

/** Bir gözün genişliğini (dikey=true) ya da yüksekliğini hedef mm yapar; en yakın uygun kayıt kaydırılır. */
fun gozOlcuAyarla(n: Node, r: MmRect, id: Int, dikey: Boolean, hedef: Int): Node? {
    if (n !is Split) return null
    val (ra, rb) = cocuklar(n, r)
    val inA = icerir(n.a, id)
    val derin = if (inA) gozOlcuAyarla(n.a, ra, id, dikey, hedef) else gozOlcuAyarla(n.b, rb, id, dikey, hedef)
    if (derin != null) return if (inA) n.copy(a = derin) else n.copy(b = derin)
    if (n.dikey != dikey) return null
    val toplam = if (dikey) r.w else r.h
    val m = Olcu.KAYIT / 2
    val lo = enAz(n.a, dikey) + m
    val hi = toplam - m - enAz(n.b, dikey)
    if (hi < lo) return null
    val yeniIlk = (if (inA) hedef + m else toplam - m - hedef).coerceIn(lo, hi)
    val yeni = n.copy(ilk = yeniIlk)
    val (nra, nrb) = cocuklar(yeni, r)
    return yeni.copy(
        a = olcekle(n.a, ra.w, ra.h, nra.w, nra.h),
        b = olcekle(n.b, rb.w, rb.h, nrb.w, nrb.h)
    )
}

// ------------------------------ Kalem (poz) ------------------------------------

data class Kalem(
    val id: Long,
    val ad: String,
    val sistem: Sistem,
    val gen: Int,
    val yuk: Int,
    val renk: Renk,
    val adet: Int,
    val kok: Node
) {
    fun icAlan(): MmRect = MmRect(Olcu.KASA, Olcu.KASA, gen - 2 * Olcu.KASA, yuk - 2 * Olcu.KASA)
}

fun yeniKalem(id: Long, ad: String, sistem: Sistem, gen: Int, yuk: Int, renk: Renk, adet: Int): Kalem =
    Kalem(
        id, ad, sistem,
        gen.coerceIn(Olcu.MIN_GEN, Olcu.MAX_GEN),
        yuk.coerceIn(Olcu.MIN_YUK, Olcu.MAX_YUK),
        renk, adet.coerceIn(1, 999),
        Leaf(0, varsayilanDolgu(sistem))
    )

/** Mevcut bölmelerle verilebilecek en küçük dış genişlik / yükseklik (mm). */
fun Kalem.enAzGen(): Int = maxOf(Olcu.MIN_GEN, enAz(kok, true) + 2 * Olcu.KASA)
fun Kalem.enAzYuk(): Int = maxOf(Olcu.MIN_YUK, enAz(kok, false) + 2 * Olcu.KASA)

fun Kalem.olcuDegistir(yeniGen: Int, yeniYuk: Int): Kalem {
    val g = yeniGen.coerceIn(enAzGen(), maxOf(enAzGen(), Olcu.MAX_GEN))
    val y = yeniYuk.coerceIn(enAzYuk(), maxOf(enAzYuk(), Olcu.MAX_YUK))
    val eski = icAlan()
    val yeni = MmRect(Olcu.KASA, Olcu.KASA, g - 2 * Olcu.KASA, y - 2 * Olcu.KASA)
    return copy(gen = g, yuk = y, kok = olcekle(kok, eski.w, eski.h, yeni.w, yeni.h))
}

/** Seçili gözün genişlik/yükseklik ölçüsünü değiştirir; mümkün değilse null. */
fun Kalem.gozOlcuUygula(id: Int, dikey: Boolean, hedef: Int): Kalem? {
    if (hedef < Olcu.MIN_GOZ) return null
    val ic = icAlan()
    val yeni = gozOlcuAyarla(kok, ic, id, dikey, hedef)
    if (yeni != null) return copy(kok = yeni)
    val kutu = yapraklar(kok, ic).firstOrNull { it.id == id } ?: return null
    val kapliyor = if (dikey) kutu.r.w == ic.w else kutu.r.h == ic.h
    if (!kapliyor) return null
    return if (dikey) olcuDegistir(hedef + 2 * Olcu.KASA, yuk) else olcuDegistir(gen, hedef + 2 * Olcu.KASA)
}

// ------------------------------ Hesap ve fiyat ---------------------------------

data class Ayar(
    val profil: Double = 150.0,      // TL / metre profil
    val cam: Double = 900.0,         // TL / m2 cam
    val panel: Double = 700.0,       // TL / m2 lambri panel
    val aksesuar: Double = 350.0,    // TL / hareketli kanat (kol, menteşe, kilit)
    val renkFarki: Double = 20.0,    // beyaz dışı renklerde profil fiyatına % ilave
    val solMentese: Boolean = true   // sol kanatta menteşe solda çizilsin
)

data class Hesap(
    val kasa: Double,        // m
    val kayit: Double,       // m
    val kanat: Double,       // m
    val cam: Double,         // m2
    val panel: Double,       // m2
    val kanatAdedi: Int,
    val alan: Double         // m2 (dış ölçü)
)

fun hesapla(k: Kalem): Hesap {
    val ic = k.icAlan()
    var kayit = 0.0
    var kanat = 0.0
    var cam = 0.0
    var panel = 0.0
    var adet = 0
    val camPay = 2.0 * (Olcu.KANAT - Olcu.CAM_BINDIRME)
    for (kb in kayitlar(k.kok, ic)) kayit += (if (kb.dikey) kb.r.h else kb.r.w) / 1000.0
    for (y in yapraklar(k.kok, ic)) {
        val w = y.r.w.toDouble()
        val h = y.r.h.toDouble()
        val n = y.dolgu.surmeAdedi()
        when {
            y.dolgu == Dolgu.PANEL -> panel += w * h / 1e6
            y.dolgu == Dolgu.SABIT -> {
                val p = 2.0 * Olcu.SABIT_CAM_PAY
                cam += maxOf(0.0, w - p) * maxOf(0.0, h - p) / 1e6
            }
            n > 0 -> {
                val wn = (w + (n - 1) * Olcu.SURME_BINDIRME) / n
                kanat += n * 2.0 * (wn + h) / 1000.0
                adet += n
                cam += n * maxOf(0.0, wn - camPay) * maxOf(0.0, h - camPay) / 1e6
            }
            else -> {
                kanat += 2.0 * (w + h) / 1000.0
                adet += 1
                cam += maxOf(0.0, w - camPay) * maxOf(0.0, h - camPay) / 1e6
            }
        }
    }
    return Hesap(
        kasa = 2.0 * (k.gen + k.yuk) / 1000.0,
        kayit = kayit, kanat = kanat, cam = cam, panel = panel,
        kanatAdedi = adet, alan = k.gen * k.yuk / 1e6
    )
}

fun birimFiyat(h: Hesap, renk: Renk, a: Ayar): Double {
    val profilM = h.kasa + h.kayit + h.kanat
    val carpan = if (renk == Renk.BEYAZ) 1.0 else 1.0 + a.renkFarki / 100.0
    return profilM * a.profil * carpan + h.cam * a.cam + h.panel * a.panel + h.kanatAdedi * a.aksesuar
}

// ------------------------------ Çizim yerleşimi --------------------------------

class CizimDuzeni(val ox: Float, val oy: Float, val olcek: Float)

fun cizimKenar(cw: Float, ch: Float): Float = (minOf(cw, ch) / 26f).coerceIn(11f, 40f) * 3f

fun cizimDuzeni(cw: Float, ch: Float, gen: Int, yuk: Int, kenar: Float): CizimDuzeni {
    val aw = maxOf(cw - 2f * kenar, 1f)
    val ah = maxOf(ch - 2f * kenar, 1f)
    val s = minOf(aw / gen, ah / yuk)
    return CizimDuzeni((cw - gen * s) / 2f, (ch - yuk * s) / 2f, s)
}

// ------------------------------ Kayıt biçimi -----------------------------------

fun dugumYaz(n: Node): String = when (n) {
    is Leaf -> "L${n.id}.${n.dolgu.name}"
    is Split -> "${if (n.dikey) 'V' else 'H'}${n.ilk}[${dugumYaz(n.a)},${dugumYaz(n.b)}]"
}

private class DugumOkuyucu(val s: String) {
    var i = 0
    fun sayi(): Int {
        val b = i
        while (i < s.length && s[i].isDigit()) i++
        return s.substring(b, i).toInt()
    }
    fun bekle(c: Char) {
        require(i < s.length && s[i] == c)
        i++
    }
    fun oku(): Node {
        val c = s[i++]
        return when (c) {
            'L' -> {
                val id = sayi()
                bekle('.')
                val b = i
                while (i < s.length && (s[i].isLetterOrDigit() || s[i] == '_')) i++
                Leaf(id, Dolgu.valueOf(s.substring(b, i)))
            }
            'V', 'H' -> {
                val ilk = sayi()
                bekle('[')
                val a = oku()
                bekle(',')
                val b = oku()
                bekle(']')
                Split(c == 'V', ilk, a, b)
            }
            else -> throw IllegalArgumentException("bad node")
        }
    }
}

fun dugumOku(s: String): Node? = try {
    val o = DugumOkuyucu(s)
    val n = o.oku()
    if (o.i == s.length) n else null
} catch (e: Exception) {
    null
}

fun kalemYaz(k: Kalem): String = listOf(
    k.id.toString(),
    java.net.URLEncoder.encode(k.ad, "UTF-8"),
    k.sistem.name, k.gen.toString(), k.yuk.toString(), k.renk.name, k.adet.toString(),
    dugumYaz(k.kok)
).joinToString("|")

fun kalemOku(satir: String): Kalem? = try {
    val p = satir.split("|")
    val kok = dugumOku(p[7])
    if (kok == null) null else Kalem(
        id = p[0].toLong(),
        ad = java.net.URLDecoder.decode(p[1], "UTF-8"),
        sistem = Sistem.valueOf(p[2]),
        gen = p[3].toInt(), yuk = p[4].toInt(),
        renk = Renk.valueOf(p[5]),
        adet = p[6].toInt(),
        kok = kok
    )
} catch (e: Exception) {
    null
}

fun kalemleriYaz(l: List<Kalem>): String = l.joinToString("\n") { kalemYaz(it) }

fun kalemleriOku(s: String): List<Kalem> =
    s.split("\n").filter { it.isNotBlank() }.mapNotNull { kalemOku(it) }

fun ayarYaz(a: Ayar): String =
    listOf(a.profil, a.cam, a.panel, a.aksesuar, a.renkFarki).joinToString(",") + "," + a.solMentese

fun ayarOku(s: String?): Ayar {
    if (s == null) return Ayar()
    return try {
        val p = s.split(",")
        Ayar(p[0].toDouble(), p[1].toDouble(), p[2].toDouble(), p[3].toDouble(), p[4].toDouble(), p[5].toBoolean())
    } catch (e: Exception) {
        Ayar()
    }
}

// ===================================================================================
// RENK PALETİ VE ÇİZİM (ekran, PDF ve JPG aynı çizim kodunu kullanır)
// ===================================================================================

class Palet(val ana: Color, val acik: Color, val koyu: Color, val cizgi: Color, val ahsap: Boolean)

fun palet(r: Renk): Palet = when (r) {
    Renk.BEYAZ -> Palet(Color(0xFFF4F5F2), Color(0xFFFFFFFF), Color(0xFFC9CED3), Color(0xFF2B3440), false)
    Renk.ANTRASIT -> Palet(Color(0xFF3B4248), Color(0xFF5B656D), Color(0xFF22272B), Color(0xFF0B0E10), false)
    Renk.ALTIN_MESE -> Palet(Color(0xFFB8803F), Color(0xFFD9A766), Color(0xFF8A5A24), Color(0xFF3D2408), true)
    Renk.VIZON -> Palet(Color(0xFF8E7F73), Color(0xFFAB9E93), Color(0xFF6B5D52), Color(0xFF2E2620), false)
}

class CizimSecenek(
    val olculer: Boolean,
    val etiketler: Boolean,
    val secili: Int?,
    val hedef: Int?,
    val solMentese: Boolean
)

private fun DrawScope.profilRam(l: Float, t: Float, r: Float, b: Float, kal: Float, pal: Palet, lw: Float) {
    val w = r - l
    val h = b - t
    if (w <= 0f || h <= 0f) return
    if (w < 2f * kal + 1f || h < 2f * kal + 1f) {
        drawRect(pal.ana, Offset(l, t), Size(w, h))
        drawRect(pal.cizgi, Offset(l, t), Size(w, h), style = Stroke(lw))
        return
    }
    fun parca(
        x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float, x4: Float, y4: Float,
        c1: Color, c2: Color, g0: Offset, g1: Offset
    ) {
        val p = Path()
        p.moveTo(x1, y1)
        p.lineTo(x2, y2)
        p.lineTo(x3, y3)
        p.lineTo(x4, y4)
        p.close()
        drawPath(p, Brush.linearGradient(listOf(c1, c2), g0, g1))
        drawPath(p, pal.cizgi, style = Stroke(lw))
    }
    parca(l, t, r, t, r - kal, t + kal, l + kal, t + kal, pal.acik, pal.ana, Offset(l, t), Offset(l, t + kal))
    parca(l, b, r, b, r - kal, b - kal, l + kal, b - kal, pal.ana, pal.koyu, Offset(l, b - kal), Offset(l, b))
    parca(l, t, l, b, l + kal, b - kal, l + kal, t + kal, pal.acik, pal.ana, Offset(l, t), Offset(l + kal, t))
    parca(r, t, r, b, r - kal, b - kal, r - kal, t + kal, pal.ana, pal.koyu, Offset(r - kal, t), Offset(r, t))
    if (pal.ahsap) {
        val gc = pal.cizgi.copy(alpha = 0.18f)
        val gw = maxOf(1f, lw * 0.6f)
        for (f in listOf(0.34f, 0.66f)) {
            drawLine(gc, Offset(l + kal, t + kal * f), Offset(r - kal, t + kal * f), gw)
            drawLine(gc, Offset(l + kal, b - kal * f), Offset(r - kal, b - kal * f), gw)
            drawLine(gc, Offset(l + kal * f, t + kal), Offset(l + kal * f, b - kal), gw)
            drawLine(gc, Offset(r - kal * f, t + kal), Offset(r - kal * f, b - kal), gw)
        }
    }
}

private fun DrawScope.cizCam(l: Float, t: Float, r: Float, b: Float, lw: Float, cizgi: Color) {
    val w = r - l
    val h = b - t
    if (w <= 1f || h <= 1f) return
    drawRect(
        Brush.linearGradient(
            listOf(Color(0xFFE6F4FE), Color(0xFFA9D2F5), Color(0xFF7DB6E8)),
            Offset(l, t), Offset(r, b)
        ),
        Offset(l, t), Size(w, h)
    )
    val p = Path()
    p.moveTo(l + w * 0.14f, b)
    p.lineTo(l + w * 0.50f, t)
    p.lineTo(l + w * 0.68f, t)
    p.lineTo(l + w * 0.32f, b)
    p.close()
    drawPath(p, Color.White.copy(alpha = 0.28f))
    drawRect(cizgi, Offset(l, t), Size(w, h), style = Stroke(lw))
}

private fun DrawScope.cizPanel(l: Float, t: Float, r: Float, b: Float, pal: Palet, lw: Float, s: Float) {
    val w = r - l
    val h = b - t
    if (w <= 1f || h <= 1f) return
    drawRect(Brush.horizontalGradient(listOf(pal.acik, pal.ana, pal.koyu), l, r), Offset(l, t), Size(w, h))
    val adim = maxOf(60f * s, 4f)
    var x = l + adim
    while (x < r - 1f) {
        drawLine(pal.cizgi.copy(alpha = 0.55f), Offset(x, t), Offset(x, b), maxOf(1f, lw * 0.7f))
        x += adim
    }
    drawRect(pal.cizgi, Offset(l, t), Size(w, h), style = Stroke(lw))
}

private fun DrawScope.cizKanat(l: Float, t: Float, r: Float, b: Float, pal: Palet, lw: Float, s: Float) {
    val kal = Olcu.KANAT * s
    val ic = (Olcu.KANAT - Olcu.CAM_BINDIRME) * s
    cizCam(l + ic, t + ic, r - ic, b - ic, lw, pal.cizgi)
    profilRam(l, t, r, b, kal, pal, lw)
}

private fun DrawScope.cizKulp(x: Float, y: Float, s: Float, lw: Float, yatay: Boolean) {
    val uzun = maxOf(8f, 110f * s)
    val kisa = maxOf(2.5f, 22f * s)
    val kw = if (yatay) uzun else kisa
    val kh = if (yatay) kisa else uzun
    val yaricap = minOf(kw, kh) / 2f
    drawRoundRect(
        color = Color.Black.copy(alpha = 0.25f),
        topLeft = Offset(x - kw / 2f + lw, y - kh / 2f + lw),
        size = Size(kw, kh),
        cornerRadius = CornerRadius(yaricap, yaricap)
    )
    drawRoundRect(
        color = Color(0xFFCBD5E1),
        topLeft = Offset(x - kw / 2f, y - kh / 2f),
        size = Size(kw, kh),
        cornerRadius = CornerRadius(yaricap, yaricap)
    )
    drawRoundRect(
        color = Color(0xFF334155),
        topLeft = Offset(x - kw / 2f, y - kh / 2f),
        size = Size(kw, kh),
        cornerRadius = CornerRadius(yaricap, yaricap),
        style = Stroke(maxOf(1f, lw * 0.6f))
    )
}

/** Açılım sembolü: kesik çizgilerin birleştiği ok ucu KOL tarafını gösterir, menteşe karşı taraftadır.
 *  Sol açılır: menteşe solda, ok sağa bakar, kol sağdadır. Vasistas: ok yukarı bakar, kol üsttedir. */
private fun DrawScope.cizSembol(
    dolgu: Dolgu, l: Float, t: Float, r: Float, b: Float, lw: Float, solMentese: Boolean, s: Float
) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(lw * 4f, lw * 3f), 0f)
    val renk = Color(0xFF0F172A)
    val cx = (l + r) / 2f
    val cy = (t + b) / 2f
    val solda = dolgu.menteseSolda(solMentese)
    val yarim = Olcu.KANAT * s * 0.5f
    if (solda != null) {
        val menteseX = if (solda) l else r
        val kolX = if (solda) r else l
        drawLine(renk, Offset(menteseX, t), Offset(kolX, cy), lw, pathEffect = dash)
        drawLine(renk, Offset(menteseX, b), Offset(kolX, cy), lw, pathEffect = dash)
        cizKulp(if (solda) r - yarim else l + yarim, cy, s, lw, false)
    }
    if (dolgu.vasistasli()) {
        drawLine(renk, Offset(l, b), Offset(cx, t), lw, pathEffect = dash)
        drawLine(renk, Offset(r, b), Offset(cx, t), lw, pathEffect = dash)
        if (solda == null) cizKulp(cx, t + yarim, s, lw, true)
    }
}

private fun DrawScope.cizOk(cx: Float, cy: Float, uzunluk: Float, saga: Boolean, lw: Float) {
    if (uzunluk <= 2f) return
    val renk = Color(0xFF0F172A)
    val h = uzunluk / 2f
    val dir = if (saga) 1f else -1f
    drawLine(renk, Offset(cx - dir * h, cy), Offset(cx + dir * h, cy), lw * 1.6f)
    val ah = maxOf(6f, h * 0.45f)
    val p = Path()
    p.moveTo(cx + dir * h, cy)
    p.lineTo(cx + dir * h - dir * ah, cy - ah * 0.6f)
    p.lineTo(cx + dir * h - dir * ah, cy + ah * 0.6f)
    p.close()
    drawPath(p, renk)
}

fun DrawScope.cizPencere(k: Kalem, d: CizimDuzeni, sec: CizimSecenek) {
    val pal = palet(k.renk)
    val s = d.olcek
    val lw = (s * 14f).coerceIn(1f, 4f)
    fun px(mm: Int): Float = d.ox + mm * s
    fun py(mm: Int): Float = d.oy + mm * s
    val l0 = px(0)
    val t0 = py(0)
    val r0 = px(k.gen)
    val b0 = py(k.yuk)
    val ic = k.icAlan()
    val liste = yapraklar(k.kok, ic)

    // gölge ve kasa zemini
    drawRect(Color.Black.copy(alpha = 0.16f), Offset(l0 + lw * 2f, t0 + lw * 2.5f), Size(r0 - l0, b0 - t0))
    drawRect(pal.koyu, Offset(l0, t0), Size(r0 - l0, b0 - t0))

    // gözler
    for (y in liste) {
        val l = px(y.r.x)
        val t = py(y.r.y)
        val r = px(y.r.sag)
        val b = py(y.r.alt)
        val n = y.dolgu.surmeAdedi()
        when {
            y.dolgu == Dolgu.PANEL -> cizPanel(l, t, r, b, pal, lw, s)
            y.dolgu == Dolgu.SABIT -> {
                cizCam(l, t, r, b, lw, pal.cizgi)
                val pay = Olcu.SABIT_CAM_PAY * s * 0.6f
                if (r - l > pay * 3f && b - t > pay * 3f) {
                    drawRect(
                        pal.cizgi.copy(alpha = 0.45f),
                        Offset(l + pay, t + pay),
                        Size(r - l - 2f * pay, b - t - 2f * pay),
                        style = Stroke(maxOf(1f, lw * 0.6f))
                    )
                }
            }
            n > 0 -> {
                val wn = (y.r.w + (n - 1) * Olcu.SURME_BINDIRME) / n.toFloat()
                for (i in 0 until n) {
                    val sx = y.r.x + i * (wn - Olcu.SURME_BINDIRME)
                    val kl = d.ox + sx * s
                    val kr = d.ox + (sx + wn) * s
                    cizKanat(kl, t, kr, b, pal, lw, s)
                    cizOk((kl + kr) / 2f, (t + b) / 2f, minOf((kr - kl) * 0.45f, (b - t) * 0.3f), i % 2 == 0, lw)
                }
            }
            else -> {
                cizKanat(l, t, r, b, pal, lw, s)
                cizSembol(y.dolgu, l, t, r, b, lw, sec.solMentese, s)
            }
        }
    }

    // orta kayıtlar
    for (kb in kayitlar(k.kok, ic)) {
        val l = px(kb.r.x)
        val t = py(kb.r.y)
        val r = px(kb.r.sag)
        val b = py(kb.r.alt)
        val renkler = listOf(pal.acik, pal.ana, pal.koyu)
        val br = if (kb.dikey) Brush.horizontalGradient(renkler, l, r) else Brush.verticalGradient(renkler, t, b)
        drawRect(br, Offset(l, t), Size(r - l, b - t))
        drawRect(pal.cizgi, Offset(l, t), Size(r - l, b - t), style = Stroke(lw))
    }

    // kasa
    profilRam(l0, t0, r0, b0, Olcu.KASA * s, pal, lw)

    // seçili ve hedef göz vurgusu
    fun vurgula(id: Int?, renk: Color, dolu: Float) {
        if (id == null) return
        val y = liste.firstOrNull { it.id == id } ?: return
        val l = px(y.r.x)
        val t = py(y.r.y)
        val w = px(y.r.sag) - l
        val h = py(y.r.alt) - t
        drawRect(renk.copy(alpha = dolu), Offset(l, t), Size(w, h))
        drawRect(renk, Offset(l, t), Size(w, h), style = Stroke(lw * 1.8f))
    }
    vurgula(sec.secili, Color(0xFF2563EB), 0.18f)
    vurgula(sec.hedef, Color(0xFFEA580C), 0.30f)

    // yazılar
    if (sec.etiketler || sec.olculer) {
        val ts = (minOf(size.width, size.height) / 26f).coerceIn(11f, 40f)
        val nc = drawContext.canvas.nativeCanvas
        val boya = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        boya.textAlign = android.graphics.Paint.Align.CENTER
        if (sec.etiketler) {
            boya.textSize = ts * 0.8f
            boya.color = android.graphics.Color.rgb(15, 23, 42)
            for (y in liste) {
                val cw = y.r.w * s
                val ch = y.r.h * s
                if (cw > ts * 4.5f && ch > ts * 3f) {
                    nc.drawText("${y.r.w}×${y.r.h}", px(y.r.x) + cw / 2f, py(y.r.y) + ch * 0.84f, boya)
                }
            }
        }
        if (sec.olculer) {
            boya.textSize = ts
            boya.color = android.graphics.Color.rgb(30, 58, 138)
            val cr = Color(0xFF1E3A8A)
            val oy2 = t0 - ts * 1.4f
            drawLine(cr, Offset(l0, oy2), Offset(r0, oy2), lw)
            drawLine(cr, Offset(l0, oy2 - ts * 0.4f), Offset(l0, oy2 + ts * 0.4f), lw)
            drawLine(cr, Offset(r0, oy2 - ts * 0.4f), Offset(r0, oy2 + ts * 0.4f), lw)
            nc.drawText("${k.gen}", (l0 + r0) / 2f, oy2 - ts * 0.35f, boya)
            val ox2 = l0 - ts * 1.4f
            drawLine(cr, Offset(ox2, t0), Offset(ox2, b0), lw)
            drawLine(cr, Offset(ox2 - ts * 0.4f, t0), Offset(ox2 + ts * 0.4f, t0), lw)
            drawLine(cr, Offset(ox2 - ts * 0.4f, b0), Offset(ox2 + ts * 0.4f, b0), lw)
            val tx = ox2 - ts * 0.35f
            val ty = (t0 + b0) / 2f
            nc.save()
            nc.rotate(-90f, tx, ty)
            nc.drawText("${k.yuk}", tx, ty, boya)
            nc.restore()
        }
    }
}

// ------------------------------ Araçlar ----------------------------------------

enum class Arac(val ad: String, val kisa: String, val dolgu: Dolgu?) {
    DIKEY("Dikey Kayıt", "Dikey", null),
    YATAY("Yatay Kayıt", "Yatay", null),
    SIL("Kayıt Sil", "Kayıt Sil", null),
    SABIT("Sabit Cam", "Sabit", Dolgu.SABIT),
    SOL("Sol Açılır", "Sol", Dolgu.SOL_ACILIR),
    SAG("Sağ Açılır", "Sağ", Dolgu.SAG_ACILIR),
    VASISTAS("Vasistas", "Vasistas", Dolgu.VASISTAS),
    SOL_CIFT("Sol Çift Açılım", "Sol Çift", Dolgu.SOL_CIFT),
    SAG_CIFT("Sağ Çift Açılım", "Sağ Çift", Dolgu.SAG_CIFT),
    SURME2("2'li Sürme", "2'li", Dolgu.SURME2),
    SURME3("3'lü Sürme", "3'lü", Dolgu.SURME3),
    SURME4("4'lü Sürme", "4'lü", Dolgu.SURME4),
    PANEL("Lambri Panel", "Lambri", Dolgu.PANEL)
}

@Composable
fun AracSimge(arac: Arac, solMentese: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val lw = maxOf(1f, w / 22f)
        val l = w * 0.1f
        val t = h * 0.1f
        val r = w * 0.9f
        val b = h * 0.9f
        val pal = palet(Renk.BEYAZ)
        val kal = w * 0.11f
        val s = w / 170f
        when (arac) {
            Arac.DIKEY -> {
                cizCam(l, t, r, b, lw, pal.cizgi)
                drawRect(pal.ana, Offset(w / 2f - kal / 2f, t), Size(kal, b - t))
                drawRect(pal.cizgi, Offset(w / 2f - kal / 2f, t), Size(kal, b - t), style = Stroke(lw))
            }
            Arac.YATAY -> {
                cizCam(l, t, r, b, lw, pal.cizgi)
                drawRect(pal.ana, Offset(l, h / 2f - kal / 2f), Size(r - l, kal))
                drawRect(pal.cizgi, Offset(l, h / 2f - kal / 2f), Size(r - l, kal), style = Stroke(lw))
            }
            Arac.SIL -> {
                cizCam(l, t, r, b, lw, pal.cizgi)
                drawLine(Color(0xFFDC2626), Offset(l, t), Offset(r, b), lw * 1.6f)
                drawLine(Color(0xFFDC2626), Offset(r, t), Offset(l, b), lw * 1.6f)
            }
            Arac.SABIT -> cizCam(l, t, r, b, lw, pal.cizgi)
            Arac.PANEL -> cizPanel(l, t, r, b, pal, lw, s)
            else -> {
                val dolgu = arac.dolgu ?: Dolgu.SABIT
                val n = dolgu.surmeAdedi()
                if (n > 0) {
                    val bw = (r - l) / n
                    for (i in 0 until n) {
                        cizCam(l + i * bw, t, l + (i + 1) * bw, b, lw, pal.cizgi)
                    }
                    cizOk((l + r) / 2f, (t + b) / 2f, (r - l) * 0.6f, true, lw)
                } else {
                    cizCam(l, t, r, b, lw, pal.cizgi)
                    profilRam(l, t, r, b, kal * 0.8f, pal, lw)
                    cizSembol(dolgu, l, t, r, b, lw * 0.8f, solMentese, s)
                }
            }
        }
    }
}

@Composable
fun KalemOnizleme(k: Kalem, ayar: Ayar, modifier: Modifier) {
    Canvas(modifier) {
        val d = cizimDuzeni(size.width, size.height, k.gen, k.yuk, 4f)
        cizPencere(k, d, CizimSecenek(false, false, null, null, ayar.solMentese))
    }
}

// ===================================================================================
// YARDIMCILAR
// ===================================================================================

fun fmt(v: Double, d: Int = 2): String = String.format(java.util.Locale("tr", "TR"), "%." + d + "f", v)
fun para(v: Double): String = String.format(java.util.Locale("tr", "TR"), "%,.0f", v)
fun ondalik(v: Double): String = if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()
fun String.sayi(varsayilan: Double): Double = this.replace(',', '.').toDoubleOrNull() ?: varsayilan

// ===================================================================================
// DEPO (telefona kaydeder)
// ===================================================================================

class Depo(ctx: Context) {
    private val pref = ctx.getSharedPreferences("prowindoor_v2", Context.MODE_PRIVATE)

    var musteri by mutableStateOf(pref.getString("musteri", "") ?: "")
        private set
    var kalemler by mutableStateOf(kalemleriOku(pref.getString("kalemler", "") ?: ""))
        private set
    var ayar by mutableStateOf(ayarOku(pref.getString("ayar", null)))
        private set

    fun musteriDegistir(s: String) {
        musteri = s
        pref.edit().putString("musteri", s).apply()
    }

    private fun kaydet(l: List<Kalem>) {
        val duzgun = l.mapIndexed { i, k -> k.copy(ad = "Poz " + (i + 1)) }
        kalemler = duzgun
        pref.edit().putString("kalemler", kalemleriYaz(duzgun)).apply()
    }

    fun kalemEkle(k: Kalem) = kaydet(kalemler + k)
    fun kalemGuncelle(k: Kalem) = kaydet(kalemler.map { if (it.id == k.id) k else it })
    fun kalemSil(id: Long) = kaydet(kalemler.filter { it.id != id })
    fun kalemKopyala(id: Long) {
        val k = kalemler.firstOrNull { it.id == id } ?: return
        kaydet(kalemler + k.copy(id = System.currentTimeMillis()))
    }

    fun ayarKaydet(a: Ayar) {
        ayar = a
        pref.edit().putString("ayar", ayarYaz(a)).apply()
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize().systemBarsPadding(), color = Color(0xFFE2E8F0)) {
                    ProWindoorApp()
                }
            }
        }
    }
}

@Composable
fun ProWindoorApp() {
    val ctx = LocalContext.current
    val depo = remember { Depo(ctx.applicationContext) }
    var ekran by rememberSaveable { mutableStateOf("liste") }
    var duzenlenenId by rememberSaveable { mutableStateOf(0L) }
    val kalem = depo.kalemler.firstOrNull { it.id == duzenlenenId }
    if (ekran == "editor" && kalem != null) {
        BackHandler { ekran = "liste" }
        EditorEkrani(
            kalem = kalem,
            ayar = depo.ayar,
            onDegis = { depo.kalemGuncelle(it) },
            onGeri = { ekran = "liste" }
        )
    } else {
        ListeEkrani(depo = depo, onAc = { id -> duzenlenenId = id; ekran = "editor" })
    }
}

// ===================================================================================
// ORTAK BİLEŞENLER
// ===================================================================================

@Composable
fun SecimChip(etiket: String, secili: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clickable { onClick() }
            .background(if (secili) Color(0xFFDBEAFE) else Color.White, RoundedCornerShape(16.dp))
            .border(
                if (secili) 1.5.dp else 1.dp,
                if (secili) Color(0xFF2563EB) else Color(0xFFCBD5E1),
                RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            etiket, fontSize = 12.sp, maxLines = 1,
            fontWeight = if (secili) FontWeight.Bold else FontWeight.Normal,
            color = Color(0xFF0F172A)
        )
    }
}

@Composable
fun RenkSecici(secili: Renk, onSec: (Renk) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Renk.entries.forEach { r ->
            val p = palet(r)
            val sec = r == secili
            Row(
                Modifier
                    .clickable { onSec(r) }
                    .background(if (sec) Color(0xFFDBEAFE) else Color.White, RoundedCornerShape(14.dp))
                    .border(
                        if (sec) 1.5.dp else 1.dp,
                        if (sec) Color(0xFF2563EB) else Color(0xFFCBD5E1),
                        RoundedCornerShape(14.dp)
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(14.dp).background(p.ana, CircleShape).border(1.dp, Color(0xFF64748B), CircleShape))
                Spacer(Modifier.width(5.dp))
                Text(
                    r.ad, fontSize = 11.sp, maxLines = 1,
                    fontWeight = if (sec) FontWeight.Bold else FontWeight.Normal,
                    color = Color(0xFF0F172A)
                )
            }
        }
    }
}

@Composable
fun SayiAlani(etiket: String, deger: String, onDeger: (String) -> Unit) {
    OutlinedTextField(
        value = deger,
        onValueChange = { onDeger(it.filter { c -> c.isDigit() || c == '.' || c == ',' }) },
        label = { Text(etiket) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
fun SayiDialog(baslik: String, ilk: Int, ipucu: String, onTamam: (Int) -> Unit, onIptal: () -> Unit) {
    var t by remember { mutableStateOf(ilk.toString()) }
    AlertDialog(
        onDismissRequest = onIptal,
        title = { Text(baslik, fontSize = 17.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(ipucu, fontSize = 12.sp, color = Color(0xFF475569))
                OutlinedTextField(
                    value = t,
                    onValueChange = { t = it.filter { c -> c.isDigit() } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = { Button(onClick = { onTamam(t.toIntOrNull() ?: ilk) }) { Text("Uygula") } },
        dismissButton = { TextButton(onClick = onIptal) { Text("İptal") } }
    )
}

@Composable
fun YeniKalemDialog(onTamam: (Sistem, Int, Int, Renk, Int) -> Unit, onIptal: () -> Unit) {
    var sistem by remember { mutableStateOf(Sistem.ACILIR) }
    var genT by remember { mutableStateOf(Sistem.ACILIR.genVarsayilan.toString()) }
    var yukT by remember { mutableStateOf(Sistem.ACILIR.yukVarsayilan.toString()) }
    var renk by remember { mutableStateOf(Renk.BEYAZ) }
    var adetT by remember { mutableStateOf("1") }
    AlertDialog(
        onDismissRequest = onIptal,
        title = { Text("Yeni kalem", fontSize = 17.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Sistem.entries.forEach { s ->
                        SecimChip(s.ad, s == sistem) {
                            sistem = s
                            genT = s.genVarsayilan.toString()
                            yukT = s.yukVarsayilan.toString()
                        }
                    }
                }
                Text(sistem.aciklama, fontSize = 11.sp, color = Color(0xFF475569))
                OutlinedTextField(
                    value = genT, onValueChange = { genT = it.filter { c -> c.isDigit() } },
                    label = { Text("Genişlik (mm)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = yukT, onValueChange = { yukT = it.filter { c -> c.isDigit() } },
                    label = { Text("Yükseklik (mm)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = adetT, onValueChange = { adetT = it.filter { c -> c.isDigit() } },
                    label = { Text("Adet") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Text("Renk", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState())) { RenkSecici(renk) { renk = it } }
            }
        },
        confirmButton = {
            Button(onClick = {
                onTamam(
                    sistem,
                    genT.toIntOrNull() ?: sistem.genVarsayilan,
                    yukT.toIntOrNull() ?: sistem.yukVarsayilan,
                    renk,
                    adetT.toIntOrNull() ?: 1
                )
            }) { Text("Oluştur ve çiz") }
        },
        dismissButton = { TextButton(onClick = onIptal) { Text("İptal") } }
    )
}

@Composable
fun AyarDialog(ayar: Ayar, onKaydet: (Ayar) -> Unit, onIptal: () -> Unit) {
    var profil by remember { mutableStateOf(ondalik(ayar.profil)) }
    var cam by remember { mutableStateOf(ondalik(ayar.cam)) }
    var panel by remember { mutableStateOf(ondalik(ayar.panel)) }
    var aksesuar by remember { mutableStateOf(ondalik(ayar.aksesuar)) }
    var renkFarki by remember { mutableStateOf(ondalik(ayar.renkFarki)) }
    var sol by remember { mutableStateOf(ayar.solMentese) }
    AlertDialog(
        onDismissRequest = onIptal,
        title = { Text("Fiyat ve görünüm ayarları", fontSize = 17.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Aşağıdaki fiyatlar örnek değerlerdir. Kendi birim fiyatlarınızı girin.", fontSize = 11.sp, color = Color(0xFF475569))
                SayiAlani("Profil (₺ / metre)", profil) { profil = it }
                SayiAlani("Cam (₺ / m²)", cam) { cam = it }
                SayiAlani("Lambri panel (₺ / m²)", panel) { panel = it }
                SayiAlani("Aksesuar (₺ / hareketli kanat)", aksesuar) { aksesuar = it }
                SayiAlani("Beyaz dışı renk farkı (% profil)", renkFarki) { renkFarki = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = sol, onCheckedChange = { sol = it })
                    Spacer(Modifier.width(8.dp))
                    Text("Sol kanatta menteşe solda, kol sağda çizilsin (ok ucu kol tarafını gösterir). Kapatırsanız sol ve sağ yer değiştirir.", fontSize = 11.sp, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onKaydet(
                    Ayar(
                        profil.sayi(ayar.profil), cam.sayi(ayar.cam), panel.sayi(ayar.panel),
                        aksesuar.sayi(ayar.aksesuar), renkFarki.sayi(ayar.renkFarki), sol
                    )
                )
            }) { Text("Kaydet") }
        },
        dismissButton = { TextButton(onClick = onIptal) { Text("İptal") } }
    )
}

// ===================================================================================
// KALEM LİSTESİ EKRANI
// ===================================================================================

@Composable
fun ListeEkrani(depo: Depo, onAc: (Long) -> Unit) {
    val ctx = LocalContext.current
    var yeniDialog by remember { mutableStateOf(false) }
    var ayarDialog by remember { mutableStateOf(false) }
    var silinecek by remember { mutableStateOf<Kalem?>(null) }
    val ayar = depo.ayar
    val genelToplam = depo.kalemler.sumOf { birimFiyat(hesapla(it), it.renk, ayar) * it.adet }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF1A365D)).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("ProWindoor", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("PVC doğrama çizim ve hesap", color = Color(0xFFBEE3F8), fontSize = 11.sp)
            }
            TextButton(onClick = { ayarDialog = true }) { Text("⚙ Ayarlar", color = Color(0xFFFBD38D)) }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = depo.musteri,
                onValueChange = { depo.musteriDegistir(it) },
                label = { Text("Müşteri adı / iş yeri") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (depo.kalemler.isEmpty()) {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Henüz kalem yok", fontWeight = FontWeight.Bold)
                        Text("Aşağıdaki \"Yeni kalem\" düğmesiyle pencere veya kapı çizmeye başlayın.", fontSize = 12.sp, color = Color(0xFF475569))
                    }
                }
            }
            depo.kalemler.forEach { k ->
                val h = hesapla(k)
                val fiyat = birimFiyat(h, k.renk, ayar) * k.adet
                Card(
                    Modifier.fillMaxWidth().clickable { onAc(k.id) },
                    colors = CardDefaults.cardColors(containerColor = Color.White)
                ) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        KalemOnizleme(k, ayar, Modifier.size(96.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(k.ad + " • " + k.sistem.ad, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text(k.renk.ad + " • " + k.gen + "×" + k.yuk + " mm • " + k.adet + " adet", fontSize = 12.sp, color = Color(0xFF475569))
                            Text(
                                "Cam " + fmt(h.cam) + " m² • Profil " + fmt(h.kasa + h.kayit + h.kanat) + " m",
                                fontSize = 11.sp, color = Color(0xFF475569)
                            )
                            Text(para(fiyat) + " ₺", fontWeight = FontWeight.Bold, color = Color(0xFF166534))
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            TextButton(onClick = { depo.kalemKopyala(k.id) }) { Text("Kopyala", fontSize = 12.sp) }
                            TextButton(onClick = { silinecek = k }) { Text("Sil", fontSize = 12.sp, color = Color(0xFFDC2626)) }
                        }
                    }
                }
            }
        }
        Surface(shadowElevation = 8.dp, color = Color.White) {
            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Genel toplam: " + para(genelToplam) + " ₺  (" + depo.kalemler.size + " kalem)",
                    fontWeight = FontWeight.Bold, fontSize = 14.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { yeniDialog = true }, modifier = Modifier.weight(1.4f)) { Text("＋ Yeni kalem") }
                    OutlinedButton(
                        onClick = {
                            if (depo.kalemler.isEmpty()) {
                                Toast.makeText(ctx, "Önce bir kalem ekleyin.", Toast.LENGTH_SHORT).show()
                            } else {
                                val uri = pdfOlustur(ctx, depo.musteri, depo.kalemler, ayar)
                                if (uri == null) {
                                    Toast.makeText(ctx, "PDF kaydedilemedi.", Toast.LENGTH_LONG).show()
                                } else {
                                    Toast.makeText(ctx, "PDF kaydedildi (İndirilenler/ProWindoor).", Toast.LENGTH_LONG).show()
                                    paylas(ctx, uri, "application/pdf")
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("PDF") }
                    OutlinedButton(
                        onClick = {
                            if (depo.kalemler.isEmpty()) {
                                Toast.makeText(ctx, "Önce bir kalem ekleyin.", Toast.LENGTH_SHORT).show()
                            } else {
                                val n = jpgOlustur(ctx, depo.musteri, depo.kalemler, ayar)
                                Toast.makeText(
                                    ctx,
                                    if (n > 0) "Galeriye kaydedildi ($n sayfa)." else "JPG kaydedilemedi.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("JPG") }
                }
            }
        }
    }

    if (yeniDialog) {
        YeniKalemDialog(
            onTamam = { sistem, g, y, renk, adet ->
                val k = yeniKalem(System.currentTimeMillis(), "Poz", sistem, g, y, renk, adet)
                depo.kalemEkle(k)
                yeniDialog = false
                onAc(k.id)
            },
            onIptal = { yeniDialog = false }
        )
    }
    if (ayarDialog) {
        AyarDialog(
            ayar = ayar,
            onKaydet = { depo.ayarKaydet(it); ayarDialog = false },
            onIptal = { ayarDialog = false }
        )
    }
    silinecek?.let { k ->
        AlertDialog(
            onDismissRequest = { silinecek = null },
            title = { Text("Kalem silinsin mi?") },
            text = { Text(k.ad + " kalıcı olarak silinecek.") },
            confirmButton = { Button(onClick = { depo.kalemSil(k.id); silinecek = null }) { Text("Sil") } },
            dismissButton = { TextButton(onClick = { silinecek = null }) { Text("Vazgeç") } }
        )
    }
}

// ===================================================================================
// ARAÇ DÜĞMESİ (dokun = seçili göze uygula, sürükle-bırak = bırakılan göze uygula)
// ===================================================================================

@Composable
fun AracChip(
    arac: Arac,
    solMentese: Boolean,
    modifier: Modifier,
    onTap: () -> Unit,
    onBasla: (Offset) -> Unit,
    onSurukle: (Offset) -> Unit,
    onBitir: () -> Unit,
    onIptal: () -> Unit
) {
    var koord by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val tapSon by rememberUpdatedState(onTap)
    val baslaSon by rememberUpdatedState(onBasla)
    val surukleSon by rememberUpdatedState(onSurukle)
    val bitirSon by rememberUpdatedState(onBitir)
    val iptalSon by rememberUpdatedState(onIptal)
    Column(
        modifier = modifier
            .onGloballyPositioned { koord = it }
            .pointerInput(arac) { detectTapGestures(onTap = { tapSon() }) }
            .pointerInput(arac) {
                detectDragGestures(
                    onDragStart = { o ->
                        val c = koord
                        if (c != null && c.isAttached) baslaSon(c.localToWindow(o))
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val c = koord
                        if (c != null && c.isAttached) surukleSon(c.localToWindow(change.position))
                    },
                    onDragEnd = { bitirSon() },
                    onDragCancel = { iptalSon() }
                )
            }
            .background(Color(0xFFF1F5F9), RoundedCornerShape(8.dp))
            .border(1.dp, Color(0xFF94A3B8), RoundedCornerShape(8.dp))
            .padding(horizontal = 2.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AracSimge(arac, solMentese, Modifier.size(34.dp))
        Text(
            arac.kisa, fontSize = 10.sp, maxLines = 1, softWrap = false,
            overflow = TextOverflow.Clip, textAlign = TextAlign.Center, color = Color(0xFF0F172A)
        )
    }
}

// ===================================================================================
// ÇİZİM (EDİTÖR) EKRANI
// ===================================================================================

@Composable
fun EditorEkrani(kalem: Kalem, ayar: Ayar, onDegis: (Kalem) -> Unit, onGeri: () -> Unit) {
    val ctx = LocalContext.current
    var gecmis by remember(kalem.id) { mutableStateOf<List<Kalem>>(emptyList()) }
    var ileri by remember(kalem.id) { mutableStateOf<List<Kalem>>(emptyList()) }
    var secili by remember(kalem.id) { mutableStateOf<Int?>(null) }
    var hedef by remember { mutableStateOf<Int?>(null) }
    var suruklenen by remember { mutableStateOf<Arac?>(null) }
    var surukPos by remember { mutableStateOf(Offset.Zero) }
    var cizimKoord by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var kokKoord by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var dialog by remember { mutableStateOf<String?>(null) }

    // ÖNEMLİ: Tüm işlemler (dokunma, sürükle-bırak, ölçü, geri al) "kalemSon" üzerinden en güncel
    // kalemi çağrı anında okur. Yerel fonksiyonların eski bir ekran karesinden kalan kopyası
    // çağrılsa bile eski poz verisi kullanılmaz; böylece kayıt attıktan sonra kanat eklemek
    // kaydı silmez ve doğru göze işler.
    val kalemSon = rememberUpdatedState(kalem)

    val ic = kalem.icAlan()
    val yaprakListe = yapraklar(kalem.kok, ic)
    val gecerliSecili: Int? = secili?.takeIf { id -> yaprakListe.any { it.id == id } }
        ?: (if (yaprakListe.size == 1) yaprakListe[0].id else null)
    val seciliKutu = yaprakListe.firstOrNull { it.id == gecerliSecili }

    fun seciliId(): Int? {
        val k = kalemSon.value
        val liste = yapraklar(k.kok, k.icAlan())
        val s = secili
        return if (s != null && liste.any { it.id == s }) s else if (liste.size == 1) liste[0].id else null
    }

    fun toast(s: String) {
        Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()
    }

    fun uygula(yeni: Kalem) {
        gecmis = (gecmis + kalemSon.value).takeLast(60)
        ileri = emptyList()
        onDegis(yeni)
    }

    fun geriAl() {
        val o = gecmis.lastOrNull() ?: return
        ileri = ileri + kalemSon.value
        gecmis = gecmis.dropLast(1)
        onDegis(o)
    }

    fun ileriAl() {
        val s = ileri.lastOrNull() ?: return
        gecmis = gecmis + kalemSon.value
        ileri = ileri.dropLast(1)
        onDegis(s)
    }

    fun aracUygula(arac: Arac, id: Int) {
        val k = kalemSon.value
        when (arac) {
            Arac.DIKEY, Arac.YATAY -> {
                val yeniKok = bol(
                    k.kok, k.icAlan(), id, arac == Arac.DIKEY,
                    enBuyukId(k.kok) + 1, Dolgu.SABIT
                )
                if (yeniKok == null) {
                    toast("Bu göz bölünemeyecek kadar küçük.")
                } else {
                    uygula(k.copy(kok = yeniKok))
                    secili = id
                }
            }
            Arac.SIL -> {
                val yeniKok = kayitSil(k.kok, id)
                if (yeniKok == null) {
                    toast("Silinecek kayıt yok.")
                } else {
                    uygula(k.copy(kok = yeniKok))
                    secili = id
                }
            }
            else -> {
                val d = arac.dolgu
                if (d != null) {
                    uygula(k.copy(kok = dolguAta(k.kok, id, d)))
                    secili = id
                }
            }
        }
    }

    fun gozBul(p: Offset): Int? {
        val k = kalemSon.value
        val boy = cizimKoord?.size ?: return null
        val cw = boy.width.toFloat()
        val ch = boy.height.toFloat()
        val d = cizimDuzeni(cw, ch, k.gen, k.yuk, cizimKenar(cw, ch))
        val mx = (p.x - d.ox) / d.olcek
        val my = (p.y - d.oy) / d.olcek
        if (mx < 0f || my < 0f || mx > k.gen || my > k.yuk) return null
        return yaprakBul(k.kok, k.icAlan(), mx, my)
    }

    fun surukle(win: Offset) {
        val kok = kokKoord
        surukPos = if (kok != null && kok.isAttached) kok.windowToLocal(win) else win
        val cz = cizimKoord
        hedef = if (cz != null && cz.isAttached) gozBul(cz.windowToLocal(win)) else null
    }

    val araclar = if (kalem.sistem == Sistem.SURME) {
        listOf(Arac.DIKEY, Arac.YATAY, Arac.SIL, Arac.SABIT, Arac.SURME2, Arac.SURME3, Arac.SURME4, Arac.PANEL)
    } else {
        listOf(Arac.DIKEY, Arac.YATAY, Arac.SIL, Arac.SABIT, Arac.SOL, Arac.SAG, Arac.VASISTAS, Arac.SOL_CIFT, Arac.SAG_CIFT, Arac.PANEL)
    }

    Box(Modifier.fillMaxSize().onGloballyPositioned { kokKoord = it }) {
        Column(Modifier.fillMaxSize()) {
            // üst çubuk
            Row(
                Modifier.fillMaxWidth().background(Color(0xFF1A365D)).padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onGeri) { Text("← Liste", color = Color.White, fontSize = 13.sp) }
                Column(Modifier.weight(1f)) {
                    Text(kalem.ad, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                    Text(kalem.sistem.ad + " • " + kalem.renk.ad, color = Color(0xFFBEE3F8), fontSize = 10.sp, maxLines = 1)
                }
                OutlinedButton(
                    onClick = { geriAl() }, enabled = gecmis.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp), modifier = Modifier.height(30.dp)
                ) { Text("↩", fontSize = 12.sp, color = if (gecmis.isNotEmpty()) Color.White else Color.Gray) }
                Spacer(Modifier.width(4.dp))
                OutlinedButton(
                    onClick = { ileriAl() }, enabled = ileri.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp), modifier = Modifier.height(30.dp)
                ) { Text("↪", fontSize = 12.sp, color = if (ileri.isNotEmpty()) Color.White else Color.Gray) }
                Spacer(Modifier.width(4.dp))
            }

            // ölçü ve renk şeridi
            Surface(color = Color(0xFFF8FAFC), modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SecimChip("Gen " + kalem.gen + " ✎", false) { dialog = "gen" }
                    SecimChip("Yük " + kalem.yuk + " ✎", false) { dialog = "yuk" }
                    SecimChip("Adet " + kalem.adet + " ✎", false) { dialog = "adet" }
                    Spacer(Modifier.width(4.dp))
                    RenkSecici(kalem.renk) { r ->
                        val k = kalemSon.value
                        if (r != k.renk) uygula(k.copy(renk = r))
                    }
                }
            }

            // araçlar
            Surface(shadowElevation = 4.dp, color = Color.White, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    araclar.chunked(5).forEach { satir ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            satir.forEach { a ->
                                AracChip(
                                    arac = a,
                                    solMentese = ayar.solMentese,
                                    modifier = Modifier.weight(1f),
                                    onTap = {
                                        val id = seciliId()
                                        if (id == null) toast("Önce çizimde bir göze dokunun.") else aracUygula(a, id)
                                    },
                                    onBasla = { win ->
                                        suruklenen = a
                                        surukle(win)
                                    },
                                    onSurukle = { win -> surukle(win) },
                                    onBitir = {
                                        val aa = suruklenen
                                        val hh = hedef
                                        if (aa != null && hh != null) aracUygula(aa, hh)
                                        suruklenen = null
                                        hedef = null
                                    },
                                    onIptal = {
                                        suruklenen = null
                                        hedef = null
                                    }
                                )
                            }
                            repeat(5 - satir.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }

            // seçili göz bilgisi
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (seciliKutu != null) {
                    Text(
                        "Seçili: " + seciliKutu.r.w + "×" + seciliKutu.r.h + " mm • " + seciliKutu.dolgu.ad,
                        fontSize = 11.sp, color = Color(0xFF1E3A8A), fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f), maxLines = 1
                    )
                    TextButton(onClick = { dialog = "gozGen" }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Genişlik ✎", fontSize = 11.sp) }
                    TextButton(onClick = { dialog = "gozYuk" }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Yükseklik ✎", fontSize = 11.sp) }
                } else {
                    Text(
                        "Bir göze dokunun, ya da aracı sürükleyip göze bırakın.",
                        fontSize = 11.sp, color = Color(0xFF475569), modifier = Modifier.padding(vertical = 10.dp)
                    )
                }
            }

            // çizim alanı
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { cizimKoord = it }
                        .pointerInput(Unit) { detectTapGestures { p -> secili = gozBul(p) } }
                ) {
                    val d = cizimDuzeni(size.width, size.height, kalem.gen, kalem.yuk, cizimKenar(size.width, size.height))
                    cizPencere(kalem, d, CizimSecenek(true, true, gecerliSecili, hedef, ayar.solMentese))
                }
            }

            // özet
            val h = hesapla(kalem)
            val bf = birimFiyat(h, kalem.renk, ayar)
            Surface(color = Color.White, shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(
                        "Kasa " + fmt(h.kasa) + " m • Kayıt " + fmt(h.kayit) + " m • Kanat " + fmt(h.kanat) + " m",
                        fontSize = 11.sp, color = Color(0xFF334155)
                    )
                    Text(
                        "Cam " + fmt(h.cam) + " m² • Hareketli kanat " + h.kanatAdedi + " adet • Alan " + fmt(h.alan) + " m²",
                        fontSize = 11.sp, color = Color(0xFF334155)
                    )
                    Text(
                        "Birim " + para(bf) + " ₺ • " + kalem.adet + " adet = " + para(bf * kalem.adet) + " ₺",
                        fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF166534)
                    )
                }
            }
        }

        // sürüklenen aracın etiketi
        suruklenen?.let { a ->
            Box(
                Modifier
                    .offset { IntOffset(surukPos.x.roundToInt() - 70, surukPos.y.roundToInt() - 150) }
                    .background(Color(0xFF1E40AF), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) { Text(a.ad, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
        }
    }

    // ölçü pencereleri
    when (dialog) {
        "gen" -> SayiDialog(
            "Genişlik (mm)", kalem.gen,
            "En az " + kalem.enAzGen() + ", en çok " + Olcu.MAX_GEN + " mm. Bölmeler orantılı güncellenir.",
            onTamam = { v ->
                val k = kalemSon.value
                val yeni = k.olcuDegistir(v, k.yuk)
                if (yeni.gen != v) toast("Ölçü " + yeni.gen + " mm olarak ayarlandı (sınır).")
                uygula(yeni)
                dialog = null
            },
            onIptal = { dialog = null }
        )
        "yuk" -> SayiDialog(
            "Yükseklik (mm)", kalem.yuk,
            "En az " + kalem.enAzYuk() + ", en çok " + Olcu.MAX_YUK + " mm. Bölmeler orantılı güncellenir.",
            onTamam = { v ->
                val k = kalemSon.value
                val yeni = k.olcuDegistir(k.gen, v)
                if (yeni.yuk != v) toast("Ölçü " + yeni.yuk + " mm olarak ayarlandı (sınır).")
                uygula(yeni)
                dialog = null
            },
            onIptal = { dialog = null }
        )
        "adet" -> SayiDialog(
            "Adet", kalem.adet, "Aynı ölçü ve düzende kaç adet üretilecek?",
            onTamam = { v ->
                uygula(kalemSon.value.copy(adet = v.coerceIn(1, 999)))
                dialog = null
            },
            onIptal = { dialog = null }
        )
        "gozGen", "gozYuk" -> {
            val dik = dialog == "gozGen"
            val id = gecerliSecili
            if (id == null || seciliKutu == null) {
                dialog = null
            } else {
                SayiDialog(
                    if (dik) "Göz genişliği (mm)" else "Göz yüksekliği (mm)",
                    if (dik) seciliKutu.r.w else seciliKutu.r.h,
                    "En az " + Olcu.MIN_GOZ + " mm. Komşu kayıt kaydırılır.",
                    onTamam = { v ->
                        val yeni = kalemSon.value.gozOlcuUygula(id, dik, v)
                        if (yeni == null) toast("Bu ölçü verilemez (komşu gözler çok küçülür).") else uygula(yeni)
                        dialog = null
                    },
                    onIptal = { dialog = null }
                )
            }
        }
        else -> Unit
    }
}

// ===================================================================================
// RAPOR (PDF ve JPG) - kalem listesi
// ===================================================================================

private const val SAYFA_W = 595
private const val SAYFA_H = 842
private const val SAYFA_KALEM = 3

private fun pencereBitmap(k: Kalem, ayar: Ayar, w: Int, h: Int): Bitmap {
    val ib = ImageBitmap(w, h)
    val cv = androidx.compose.ui.graphics.Canvas(ib)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, cv, Size(w.toFloat(), h.toFloat())) {
        drawRect(Color.White)
        val d = cizimDuzeni(size.width, size.height, k.gen, k.yuk, cizimKenar(size.width, size.height))
        cizPencere(k, d, CizimSecenek(true, true, null, null, ayar.solMentese))
    }
    return ib.asAndroidBitmap()
}

private fun raporSayfalari(musteri: String, kalemler: List<Kalem>, ayar: Ayar): List<(AndroidCanvas) -> Unit> {
    val sayfaSayisi = maxOf(1, (kalemler.size + SAYFA_KALEM - 1) / SAYFA_KALEM)
    val genelToplam = kalemler.sumOf { birimFiyat(hesapla(it), it.renk, ayar) * it.adet }
    val tarih = java.text.SimpleDateFormat("dd.MM.yyyy", java.util.Locale("tr", "TR")).format(java.util.Date())
    return (0 until sayfaSayisi).map { sayfa ->
        val ciz: (AndroidCanvas) -> Unit = { c ->
            c.drawColor(AndroidColor.WHITE)
            val baslik = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
            baslik.color = AndroidColor.rgb(26, 54, 93)
            baslik.textSize = 18f
            baslik.typeface = android.graphics.Typeface.DEFAULT_BOLD
            val metin = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
            metin.color = AndroidColor.rgb(30, 41, 59)
            metin.textSize = 10.5f
            val kalin = AndroidPaint(metin)
            kalin.typeface = android.graphics.Typeface.DEFAULT_BOLD
            val sag = AndroidPaint(metin)
            sag.textAlign = AndroidPaint.Align.RIGHT
            val orta = AndroidPaint(metin)
            orta.textAlign = AndroidPaint.Align.CENTER
            val cerceve = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
            cerceve.color = AndroidColor.rgb(203, 213, 225)
            cerceve.style = AndroidPaint.Style.STROKE
            cerceve.strokeWidth = 1f
            val resim = AndroidPaint(AndroidPaint.FILTER_BITMAP_FLAG)

            c.drawText("ProWindoor - Kalem Listesi", 32f, 38f, baslik)
            c.drawText("Müşteri: " + musteri.ifBlank { "-" }, 32f, 58f, kalin)
            c.drawText("Tarih: " + tarih, (SAYFA_W - 32).toFloat(), 58f, sag)

            for (j in 0 until SAYFA_KALEM) {
                val idx = sayfa * SAYFA_KALEM + j
                if (idx >= kalemler.size) break
                val k = kalemler[idx]
                val h = hesapla(k)
                val bf = birimFiyat(h, k.renk, ayar)
                val y0 = 76f + j * 236f
                c.drawRect(32f, y0, (SAYFA_W - 32).toFloat(), y0 + 226f, cerceve)
                val bmp = pencereBitmap(k, ayar, 420, 420)
                c.drawBitmap(bmp, null, RectF(40f, y0 + 8f, 250f, y0 + 218f), resim)
                var y = y0 + 26f
                c.drawText(k.ad + "  •  " + k.sistem.ad, 262f, y, kalin); y += 18f
                c.drawText("Renk: " + k.renk.ad, 262f, y, metin); y += 16f
                c.drawText("Ölçü: " + k.gen + " x " + k.yuk + " mm     Adet: " + k.adet, 262f, y, metin); y += 16f
                c.drawText("Kasa profili: " + fmt(h.kasa) + " m", 262f, y, metin); y += 16f
                c.drawText("Kayıt profili: " + fmt(h.kayit) + " m", 262f, y, metin); y += 16f
                c.drawText("Kanat profili: " + fmt(h.kanat) + " m", 262f, y, metin); y += 16f
                c.drawText("Cam alanı: " + fmt(h.cam) + " m²", 262f, y, metin); y += 16f
                c.drawText("Panel alanı: " + fmt(h.panel) + " m²", 262f, y, metin); y += 16f
                c.drawText("Hareketli kanat: " + h.kanatAdedi + " adet", 262f, y, metin); y += 20f
                c.drawText("Birim fiyat: " + para(bf) + " TL", 262f, y, metin); y += 16f
                c.drawText("Toplam: " + para(bf * k.adet) + " TL", 262f, y, kalin)
            }
            if (sayfa == sayfaSayisi - 1) {
                val ust = AndroidPaint(baslik)
                ust.textSize = 14f
                ust.textAlign = AndroidPaint.Align.RIGHT
                c.drawText("GENEL TOPLAM: " + para(genelToplam) + " TL", (SAYFA_W - 32).toFloat(), (SAYFA_H - 52).toFloat(), ust)
            }
            c.drawText("Fiyatlar tahminidir. Profil ve cam ölçüleri yaklaşık hesaplanır.", 32f, (SAYFA_H - 28).toFloat(), metin)
            c.drawText("Sayfa " + (sayfa + 1) + "/" + sayfaSayisi, (SAYFA_W - 32).toFloat(), (SAYFA_H - 28).toFloat(), sag)
        }
        ciz
    }
}

private fun guvenliAd(s: String): String =
    s.replace(Regex("[^A-Za-z0-9ğüşıöçĞÜŞİÖÇ_-]+"), "_").trim('_').ifBlank { "Musteri" }

private fun disaAktar(ctx: Context, ad: String, mime: String, yaz: (java.io.OutputStream) -> Unit): Uri? {
    val resolver = ctx.contentResolver
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resim = mime.startsWith("image")
        val degerler = ContentValues()
        degerler.put(MediaStore.MediaColumns.DISPLAY_NAME, ad)
        degerler.put(MediaStore.MediaColumns.MIME_TYPE, mime)
        degerler.put(MediaStore.MediaColumns.RELATIVE_PATH, if (resim) "Pictures/ProWindoor" else "Download/ProWindoor")
        degerler.put(MediaStore.MediaColumns.IS_PENDING, 1)
        val koleksiyon = if (resim) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(koleksiyon, degerler) ?: return null
        try {
            val out = resolver.openOutputStream(uri)
            if (out == null) {
                resolver.delete(uri, null, null)
                return null
            }
            out.use { yaz(it) }
            degerler.clear()
            degerler.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, degerler, null, null)
            return uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            return null
        }
    } else {
        val dir = ctx.getExternalFilesDir(null) ?: return null
        val f = java.io.File(dir, ad)
        return try {
            f.outputStream().use { yaz(it) }
            Uri.fromFile(f)
        } catch (e: Exception) {
            null
        }
    }
}

fun pdfOlustur(ctx: Context, musteri: String, kalemler: List<Kalem>, ayar: Ayar): Uri? {
    val doc = PdfDocument()
    try {
        val sayfalar = raporSayfalari(musteri, kalemler, ayar)
        sayfalar.forEachIndexed { i, ciz ->
            val bilgi = PdfDocument.PageInfo.Builder(SAYFA_W, SAYFA_H, i + 1).create()
            val sayfa = doc.startPage(bilgi)
            ciz(sayfa.canvas)
            doc.finishPage(sayfa)
        }
        val ad = "ProWindoor_" + guvenliAd(musteri) + "_" + System.currentTimeMillis() + ".pdf"
        return disaAktar(ctx, ad, "application/pdf") { out -> doc.writeTo(out) }
    } catch (e: Exception) {
        return null
    } finally {
        doc.close()
    }
}

/** Her rapor sayfasını bir JPG olarak galeriye kaydeder; kaydedilen sayfa sayısını döndürür. */
fun jpgOlustur(ctx: Context, musteri: String, kalemler: List<Kalem>, ayar: Ayar): Int {
    var kaydedilen = 0
    try {
        val sayfalar = raporSayfalari(musteri, kalemler, ayar)
        val taban = "ProWindoor_" + guvenliAd(musteri) + "_" + System.currentTimeMillis()
        sayfalar.forEachIndexed { i, ciz ->
            val bmp = Bitmap.createBitmap(SAYFA_W * 2, SAYFA_H * 2, Bitmap.Config.ARGB_8888)
            val cv = AndroidCanvas(bmp)
            cv.scale(2f, 2f)
            ciz(cv)
            val uri = disaAktar(ctx, taban + "_" + (i + 1) + ".jpg", "image/jpeg") { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            if (uri != null) kaydedilen++
            bmp.recycle()
        }
    } catch (e: Exception) {
        return kaydedilen
    }
    return kaydedilen
}

fun paylas(ctx: Context, uri: Uri, mime: String) {
    if (uri.scheme != "content") return
    try {
        val i = Intent(Intent.ACTION_SEND)
        i.type = mime
        i.putExtra(Intent.EXTRA_STREAM, uri)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val secici = Intent.createChooser(i, "Paylaş")
        secici.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(secici)
    } catch (e: Exception) {
        // paylaşım uygulaması yoksa sessizce geç; dosya zaten kaydedildi
    }
}
