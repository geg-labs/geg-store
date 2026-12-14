package com.geg.store

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.provider.Settings
import android.util.TypedValue
import android.widget.TextView
import androidx.core.graphics.PathParser

/**
 * Vocabulário visual do GEG Labs Design System (geg-labs/geg-design) para views programáticas.
 * Cores só por papel (R.color.geg_*), medidas do dimens.xml gerado pelo `geg-ds android`.
 * Nada de hex ou espaçamento inventado aqui ou nas telas.
 */
class Ui(val ctx: Context) {
    private val res = ctx.resources
    val densidade = res.displayMetrics.density

    fun px(dp: Int) = (dp * densidade).toInt()
    fun pxf(dp: Float) = dp * densidade
    fun dimen(id: Int) = res.getDimensionPixelSize(id)
    fun dimenF(id: Int) = res.getDimension(id)
    fun cor(id: Int) = ctx.getColor(id)

    /** Mesma cor com outra opacidade (0..1). */
    fun alfa(cor: Int, a: Float) = Color.argb((a * 255).toInt(), Color.red(cor), Color.green(cor), Color.blue(cor))

    val escuro get() = !res.getBoolean(R.bool.tema_claro)

    /** Animações desligadas no sistema (Opções do desenvolvedor / Acessibilidade → remover animações). */
    val movimentoReduzido get() =
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

    fun duracaoCurta() = res.getInteger(R.integer.geg_mov_curta).toLong()
    fun duracaoMedia() = res.getInteger(R.integer.geg_mov_media).toLong()

    // ---------- tipografia (Plus Jakarta Sans; pesos do core: corpo/meta 500, item/botão/seção 700, título 800) ----------

    val medium: Typeface by lazy { fonte("PlusJakartaSans-Medium", Typeface.NORMAL) }
    val bold: Typeface by lazy { fonte("PlusJakartaSans-Bold", Typeface.BOLD) }
    val extra: Typeface by lazy { fonte("PlusJakartaSans-ExtraBold", Typeface.BOLD) }

    private fun fonte(nome: String, reserva: Int): Typeface = try {
        Typeface.createFromAsset(ctx.assets, "fontes/$nome.ttf")
    } catch (e: Exception) {
        Typeface.create(Typeface.SANS_SERIF, reserva)
    }

    /** Aplica fonte, tamanho (dimen em sp) e cor de papel. */
    fun estilo(t: TextView, fonte: Typeface, tamanho: Int, cor: Int) {
        t.typeface = fonte
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, dimenF(tamanho))
        t.setTextColor(cor(cor))
        t.includeFontPadding = false
    }

    // ---------- formas ----------

    fun forma(cor: Int, raio: Float) = GradientDrawable().apply { setColor(cor); cornerRadius = raio }

    /** Toque/foco: ondulação do sistema com a cor do conteúdo a 16%. `mascara` limita ao formato. */
    fun toque(fundo: Drawable?, conteudo: Int, raio: Float) =
        RippleDrawable(ColorStateList.valueOf(alfa(conteudo, 0.16f)), fundo, forma(Color.BLACK, raio))

    /** Borda branca a 6% que os cartões, menus e diálogos ganham no escuro (no claro: nada). */
    fun bordaEscuro(g: GradientDrawable) = g.apply { if (escuro) setStroke(px(1), alfa(Color.WHITE, 0.06f)) }

    val transparente get() = ColorDrawable(Color.TRANSPARENT)
}

/** Ícones de traço do design system (viewBox 24, traço 2, pontas redondas). Caminhos de @geg-labs/core (ICONES). */
object Icones {
    const val FLASK = "M9 3h6M10 3v6L4.5 18.5A1.7 1.7 0 0 0 6 21h12a1.7 1.7 0 0 0 1.5-2.5L14 9V3M7 15h10"
    const val MAIS_OPCOES = "M12 5h.01M12 12h.01M12 19h.01"
    const val DOWNLOAD = "M12 3v12M7 10l5 5 5-5M5 21h14"
    const val UPLOAD = "M12 21V9M7 14l5-5 5 5M5 3h14"
    const val CHECK = "M20 6 9 17l-5-5"
    const val REFRESH = "M21 12a9 9 0 1 1-3-6.7L21 8M21 3v5h-5"
    const val X = "M18 6 6 18M6 6l12 12"
    const val ALERTA = "M12 3 2 21h20L12 3zM12 10v4M12 17h.01"
    const val PLUS = "M12 5v14M5 12h14"
    const val LOCK = "M5 11h14v10H5zM8 11V7a4 4 0 0 1 8 0v4"

    /** Faixas onduladas do ícone de app (forma "casa"), caixa 40 × 40 (FAIXAS_ICONE). */
    val FAIXAS = listOf("M-4 12C4 6 10 18 20 12S34 4 44 12" to 0.12f, "M-4 34C6 28 14 40 24 33S38 28 44 32" to 0.10f)

    /** Traços da cobrinha do cabeçalho na caixa 412 × 212 (TRACOS_CABECALHO). */
    const val COBRINHA_A = "M-30 70C40 20 100 120 180 70C260 20 320 0 440 70"
    const val COBRINHA_B = "M200 186C260 126 320 226 440 146"

    private val cache = HashMap<String, Path>()
    fun caminho(d: String): Path = cache.getOrPut(d) { PathParser.createPathFromPathData(d) }
}

/** Ícone de traço como Drawable (para TextView, ImageView e botões). `traco` em unidades do viewBox 24. */
class Glifo(private val d: String, cor: Int, private val tamanho: Int, traco: Float = 2f) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        color = cor; strokeWidth = traco
    }
    override fun draw(c: Canvas) {
        val b = bounds
        val s = minOf(b.width(), b.height()) / 24f
        c.save()
        c.translate(b.left + (b.width() - 24 * s) / 2, b.top + (b.height() - 24 * s) / 2)
        c.scale(s, s)
        c.drawPath(Icones.caminho(d), paint)
        c.restore()
    }

    fun cor(c: Int) { paint.color = c; invalidateSelf() }
    override fun getIntrinsicWidth() = tamanho
    override fun getIntrinsicHeight() = tamanho
    override fun setAlpha(a: Int) { paint.alpha = a; invalidateSelf() }
    override fun setColorFilter(cf: ColorFilter?) { paint.colorFilter = cf; invalidateSelf() }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
