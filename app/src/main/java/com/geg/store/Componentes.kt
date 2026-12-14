package com.geg.store

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.SystemClock
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/*
 * Componentes do design system recriados em views (a GEG Store não usa @geg-labs/react|native).
 * Nomes iguais aos do catálogo do geg-design: Botao, BotaoIcone, TituloSecao, Grupo, IconeApp,
 * ProgressoOnda, Cobrinha, Esqueleto, Vazio, Alerta, Menu, Dialogo, Campo, Caixa.
 */

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun lp(w: Int = MATCH, h: Int = WRAP, peso: Float = 0f, bloco: LinearLayout.LayoutParams.() -> Unit = {}) =
    LinearLayout.LayoutParams(w, h, peso).apply(bloco)

fun View.recorte(raio: Float) {
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, raio)
    }
    clipToOutline = true
}

fun View.marcarTitulo() { if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true }

/** Decorativo: fora da leitura de tela. */
fun View.decorativo() = apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }

// ---------- Botao ----------

/** Ênfases do Botão (pílulas e tons, sem bordas). Uma PRIMARIA por contexto. */
enum class Enfase { PRIMARIA, TONAL, NEUTRO, ERRO, SOBRE_ERRO }

/**
 * Pílula de altura `geg_altura_controle` dentro de um alvo de toque de 48.
 * Ícone 16 + 6 à esquerda do rótulo.
 */
fun Ui.botao(rotulo: String, icone: String?, enfase: Enfase, aoPressionar: () -> Unit): TextView {
    val (fundo, tinta) = when (enfase) {
        Enfase.PRIMARIA -> R.color.geg_primaria to R.color.geg_sobre_primaria
        Enfase.TONAL -> R.color.geg_primaria_suave to R.color.geg_sobre_primaria_suave
        Enfase.NEUTRO -> R.color.geg_neutro_tonal to R.color.geg_texto
        Enfase.ERRO -> R.color.geg_erro_suave to R.color.geg_sobre_erro_suave
        Enfase.SOBRE_ERRO -> R.color.geg_superficie to R.color.geg_erro
    }
    val altura = dimen(R.dimen.geg_altura_controle)
    val alvo = maxOf(dimen(R.dimen.geg_alvo_toque), px(48))
    val folga = (alvo - altura) / 2
    val raio = altura / 2f
    return TextView(ctx).apply {
        text = rotulo
        estilo(this, bold, R.dimen.loja_texto_botao, tinta)
        gravity = Gravity.CENTER
        maxLines = 1
        val h = (altura * 0.4f).toInt()
        setPadding(h, folga, h, folga)
        minHeight = alvo
        if (icone != null) {
            setCompoundDrawablesRelativeWithIntrinsicBounds(Glifo(icone, cor(tinta), px(16)), null, null, null)
            compoundDrawablePadding = px(6)
        }
        background = InsetDrawable(toque(forma(cor(fundo), raio), cor(tinta), raio), 0, folga, 0, folga)
        isFocusable = true
        setOnClickListener { aoPressionar() }
        accessibilityDelegate = papel("android.widget.Button")
    }
}

/** BotaoIcone: alvo de 48, círculo de toque, `rotulo` obrigatório para leitores de tela. */
fun Ui.botaoIcone(icone: String, rotulo: String, traco: Float = 2f, aoPressionar: (View) -> Unit) =
    ImageView(ctx).apply {
        val g = Glifo(icone, cor(R.color.geg_texto), px(24), traco)
        setImageDrawable(g)
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = rotulo
        val alvo = maxOf(dimen(R.dimen.geg_alvo_toque), px(48))
        layoutParams = lp(alvo, alvo)
        background = toque(null, cor(R.color.geg_texto), alvo / 2f)
        isFocusable = true
        setOnClickListener { aoPressionar(it) }
    }

fun papel(classe: String, marcado: Boolean? = null) = object : View.AccessibilityDelegate() {
    override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        info.className = classe
        if (marcado != null) { info.isCheckable = true; info.isChecked = marcado }
    }
}

// ---------- TituloSecao e Grupo ----------

/** Título de seção: 13, peso de seção, maiúsculas, `texto-2`. Agrupa pelo texto, não por caixa. */
fun Ui.tituloSecao(texto: String) = TextView(ctx).apply {
    text = texto
    estilo(this, bold, R.dimen.loja_texto_secao, R.color.geg_texto_2)
    isAllCaps = true
    letterSpacing = 0.08f
    setPadding(px(2), dimen(R.dimen.loja_secao_antes), px(2), px(6))
    marcarTitulo()
}

/** Grupo: uma superfície com as linhas separadas por divisórias (contorno) alinhadas ao texto. */
fun Ui.grupo(linhas: List<View>, recuoDivisoria: Int) = LinearLayout(ctx).apply {
    orientation = LinearLayout.VERTICAL
    val raio = dimenF(R.dimen.geg_raio_cartao)
    background = bordaEscuro(forma(cor(R.color.geg_superficie), raio))
    recorte(raio)
    linhas.forEachIndexed { i, v ->
        if (i > 0) addView(View(ctx).apply { setBackgroundColor(cor(R.color.geg_contorno)) }.decorativo(),
            lp(h = maxOf(1, px(1))) { marginStart = recuoDivisoria })
        addView(v)
    }
}

// ---------- IconeApp ----------

/**
 * Ícone de app: imagem real se houver; senão o reserva da casa (gradiente icone-inicio → icone-fim,
 * faixas onduladas e a inicial ou um glifo em `sobre-cabecalho`).
 */
fun Ui.iconeApp(tamanho: Int, raio: Float, imagem: Drawable?, inicial: String? = null, glifo: String? = null): View {
    val caixa = FrameLayout(ctx).apply { recorte(raio); decorativo() }
    if (imagem != null) {
        caixa.addView(ImageView(ctx).apply { setImageDrawable(imagem); scaleType = ImageView.ScaleType.FIT_CENTER }, FrameLayout.LayoutParams(MATCH, MATCH))
        return caixa
    }
    caixa.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(cor(R.color.geg_icone_inicio), cor(R.color.geg_icone_fim)))
    caixa.foreground = FaixasIcone(cor(R.color.geg_sobre_cabecalho))
    if (glifo != null) {
        caixa.addView(ImageView(ctx).apply {
            setImageDrawable(Glifo(glifo, cor(R.color.geg_sobre_cabecalho), tamanho * 28 / 52, 2f))
            scaleType = ImageView.ScaleType.CENTER
        }, FrameLayout.LayoutParams(MATCH, MATCH))
    } else {
        caixa.addView(TextView(ctx).apply {
            text = inicial ?: "?"
            estilo(this, extra, R.dimen.geg_texto_titulo, R.color.geg_sobre_cabecalho)
            gravity = Gravity.CENTER
        }, FrameLayout.LayoutParams(MATCH, MATCH))
    }
    return caixa
}

/** As duas faixas onduladas brancas do ícone de app (caixa 40 × 40). */
class FaixasIcone(private val cor: Int) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = 6f }
    override fun draw(c: Canvas) {
        val s = bounds.width() / 40f
        c.save(); c.clipRect(bounds); c.translate(bounds.left.toFloat(), bounds.top.toFloat()); c.scale(s, bounds.height() / 40f)
        for ((d, a) in Icones.FAIXAS) { p.color = cor; p.alpha = (a * 255).toInt(); c.drawPath(Icones.caminho(d), p) }
        c.restore()
    }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

// ---------- Cobrinha ----------

enum class PosicaoCobrinha { CANTO, BASE }

/**
 * A cobrinha da casa (traços do cabeçalho em 412 × 212), escalada pela largura e ancorada no topo.
 * Num cabeçalho neutro, a cor é `primaria` e a opacidade é a da intensidade média × 1,7 (regra do core).
 */
class Cobrinha(private val cor: Int, private val posicao: PosicaoCobrinha, private val opacidade: Float = 0.09f * 1.7f) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val a = Icones.caminho(Icones.COBRINHA_A)
    private val b = Icones.caminho(Icones.COBRINHA_B)
    private val c = Icones.caminho("M-20 176C40 136 80 206 140 166")

    override fun draw(cv: Canvas) {
        val s = bounds.width() / 412f
        cv.save(); cv.clipRect(bounds); cv.translate(bounds.left.toFloat(), bounds.top.toFloat()); cv.scale(s, s)
        when (posicao) {
            PosicaoCobrinha.CANTO -> {
                cv.translate(220f, -20f); cv.scale(.62f, .62f)
                traco(cv, a, 34f, opacidade * 1.3f)
                cv.translate(-60f, -70f); traco(cv, b, 34f, opacidade)
            }
            PosicaoCobrinha.BASE -> {
                // ancora no pé da área: o desenho de 212 de altura termina no fim dos limites
                cv.translate(0f, bounds.height() / s - 212f)
                cv.save(); cv.translate(0f, 118f); traco(cv, a, 34f, opacidade * 1.2f); cv.restore()
                cv.save(); cv.translate(250f, -40f); traco(cv, c, 30f, opacidade); cv.restore()
            }
        }
        cv.restore()
    }

    private fun traco(cv: Canvas, path: Path, largura: Float, alfa: Float) {
        p.color = cor; p.alpha = (alfa.coerceAtMost(1f) * 255).toInt(); p.strokeWidth = largura
        cv.drawPath(path, p)
    }

    override fun setAlpha(a: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

// ---------- ProgressoOnda ----------

/**
 * A onda da identidade (ONDA do core: amplitude 2, comprimento 12, traço 3).
 * Determinado: onda até o valor e trilho reto depois; assenta ao chegar em 100%. `null` = indeterminado.
 * A fase vem do relógio, então uma view recriada continua de onde a anterior estava.
 */
class ProgressoOnda(ctx: Context, private val ui: Ui) : View(ctx) {
    var valor: Float? = null
        set(v) { field = v; invalidate() }
    private val traco = ui.pxf(3f)
    private val amplitude = ui.pxf(2f)
    private val comprimento = ui.pxf(12f)
    private val onda = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = traco; color = ui.cor(R.color.geg_primaria)
    }
    private val trilho = Paint(onda).apply { color = ui.cor(R.color.geg_trilho) }
    private val path = Path()
    private val reduzido = ui.movimentoReduzido

    init { decorativo() }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), ui.px(12))

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val y = height / 2f
        val v = valor?.coerceIn(0f, 1f)
        val x1 = if (v == null) w else v * w
        if (v != null && x1 < w) c.drawLine(min(w, x1 + ui.pxf(8f)), y, w - traco / 2, y, trilho)
        if (x1 <= 0f) return
        val amp = if (v == null) amplitude else amplitude * min(1f, (1 - v) / 0.45f)
        val movendo = amp > 0f && !reduzido
        val fase = if (movendo) (SystemClock.uptimeMillis() % 1500L) / 1500f * comprimento else 0f
        path.reset()
        var x = traco / 2
        path.moveTo(x, y + amp * sin(((x - fase) / comprimento) * 2 * PI).toFloat())
        while (x < x1) {
            x = min(x1, x + ui.pxf(1.5f))
            path.lineTo(x, y + amp * sin(((x - fase) / comprimento) * 2 * PI).toFloat())
        }
        c.drawPath(path, onda)
        if (movendo) postInvalidateOnAnimation()
    }
}

// ---------- Esqueleto, Vazio, Alerta ----------

/** Pulso do esqueleto (o único loop permitido além do progresso). Parado com movimento reduzido. */
fun Ui.pulsar(v: View) {
    if (movimentoReduzido) return
    ObjectAnimator.ofFloat(v, View.ALPHA, 1f, 0.55f).apply {
        duration = 800; repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE
        start()
    }
}

fun Ui.barraEsqueleto(largura: Int, altura: Int) = View(ctx).apply {
    background = forma(cor(R.color.geg_esqueleto), px(6).toFloat())
    layoutParams = lp(largura, altura)
}

/** Vazio: área `primaria-sutil` com a cobrinha discreta na base, um título, uma frase e uma ação. */
fun Ui.vazio(titulo: String, texto: String, acao: View?) = LinearLayout(ctx).apply {
    orientation = LinearLayout.VERTICAL
    gravity = Gravity.CENTER_HORIZONTAL
    val raio = dimenF(R.dimen.geg_raio_cartao)
    background = forma(cor(R.color.geg_primaria_sutil), raio)
    foreground = Cobrinha(cor(R.color.geg_primaria), PosicaoCobrinha.BASE)
    recorte(raio)
    setPadding(px(20), px(24), px(20), px(20))
    addView(TextView(ctx).apply {
        text = titulo; gravity = Gravity.CENTER
        estilo(this, bold, R.dimen.loja_texto_item, R.color.geg_texto); marcarTitulo()
    })
    addView(TextView(ctx).apply {
        text = texto; gravity = Gravity.CENTER
        estilo(this, medium, R.dimen.geg_texto_corpo, R.color.geg_texto_2)
        setLineSpacing(0f, 1.3f)
    }, lp { topMargin = px(6) })
    if (acao != null) addView(acao, lp(WRAP) { topMargin = px(10) })
}

/** Alerta de erro da tela: `erro-suave`, ícone de alerta, `O que houve · o que fazer` e a ação de repetir. */
fun Ui.alertaErro(titulo: String, texto: String, acao: View) = LinearLayout(ctx).apply {
    orientation = LinearLayout.HORIZONTAL
    background = forma(cor(R.color.geg_erro_suave), dimenF(R.dimen.geg_raio_campo))
    setPadding(px(14), px(14), px(14), px(6))
    addView(ImageView(ctx).apply { setImageDrawable(Glifo(Icones.ALERTA, cor(R.color.geg_erro), px(20))); decorativo() },
        lp(px(20), px(20)) { marginEnd = px(12) })
    addView(LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(ctx).apply { text = titulo; estilo(this, bold, R.dimen.geg_texto_corpo, R.color.geg_sobre_erro_suave) })
        addView(TextView(ctx).apply {
            text = texto; estilo(this, medium, R.dimen.geg_texto_corpo, R.color.geg_sobre_erro_suave)
            setLineSpacing(0f, 1.3f)
        }, lp { topMargin = px(4) })
        addView(acao, lp(WRAP) { topMargin = px(4) })
    }, lp(0, WRAP, 1f))
    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
}

// ---------- Menu ----------

class ItemMenu(val icone: String, val rotulo: String, val acao: () -> Unit)

/** Menu ancorado no ⋮, alinhado à direita: cartão `superficie`, raio de menu, itens com ícone 20 + 14. */
fun Ui.menu(ancora: View, itens: List<ItemMenu>) {
    lateinit var janela: PopupWindow
    val raio = dimenF(R.dimen.loja_raio_menu)
    val lista = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(0, px(8), 0, px(8))
        for (it in itens) addView(TextView(ctx).apply {
            text = it.rotulo
            estilo(this, medium, R.dimen.geg_texto_corpo, R.color.geg_texto)
            gravity = Gravity.CENTER_VERTICAL
            minHeight = maxOf(dimen(R.dimen.geg_alvo_toque), px(48))
            setPadding(px(20), 0, px(20), 0)
            setCompoundDrawablesRelativeWithIntrinsicBounds(Glifo(it.icone, cor(R.color.geg_texto_2), px(20)), null, null, null)
            compoundDrawablePadding = px(14)
            background = toque(null, cor(R.color.geg_texto), 0f)
            isFocusable = true
            accessibilityDelegate = papel("android.widget.Button")
            setOnClickListener { _ -> janela.dismiss(); it.acao() }
        })
    }
    janela = PopupWindow(lista, px(232), WRAP, true).apply {
        setBackgroundDrawable(bordaEscuro(forma(cor(R.color.geg_superficie), raio)))
        elevation = pxf(14f)
        animationStyle = 0
        isOutsideTouchable = true
    }
    lista.recorte(raio)
    janela.showAsDropDown(ancora, -px(6), -ancora.height + px(4), Gravity.END)
    if (!movimentoReduzido) {
        lista.pivotX = px(232).toFloat(); lista.pivotY = 0f
        lista.scaleX = .92f; lista.scaleY = .92f; lista.alpha = 0f
        lista.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(150).setInterpolator(DecelerateInterpolator()).start()
    }
}

// ---------- Dialogo, Campo, Caixa ----------

class AcaoDialogo(val rotulo: String, val principal: Boolean, val acao: () -> Unit)

/** Diálogo: cartão `superficie`, raio 28, fundo escurecido a 40%, ações à direita (a principal por último). */
fun Ui.dialogo(titulo: String, mensagem: String?, conteudo: View?, acoes: List<AcaoDialogo>): Dialog {
    val d = Dialog(ctx)
    d.requestWindowFeature(Window.FEATURE_NO_TITLE)
    val raio = dimenF(R.dimen.loja_raio_dialogo)
    val corpo = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = bordaEscuro(forma(cor(R.color.geg_superficie), raio))
        setPadding(px(24), px(24), px(24), px(16))
        addView(TextView(ctx).apply { text = titulo; estilo(this, extra, R.dimen.geg_texto_titulo, R.color.geg_texto); marcarTitulo() })
        if (mensagem != null) addView(TextView(ctx).apply {
            text = mensagem; estilo(this, medium, R.dimen.geg_texto_corpo, R.color.geg_texto_2); setLineSpacing(0f, 1.3f)
        }, lp { topMargin = px(8) })
        if (conteudo != null) addView(conteudo, lp { topMargin = px(16) })
        addView(LinearLayout(ctx).apply {
            gravity = Gravity.END
            acoes.forEachIndexed { i, a ->
                addView(botao(a.rotulo, null, if (a.principal) Enfase.PRIMARIA else Enfase.NEUTRO) { d.dismiss(); a.acao() },
                    lp(WRAP) { if (i > 0) marginStart = px(8) })
            }
        }, lp { topMargin = px(16) })
    }
    d.setContentView(corpo)
    d.window?.apply {
        setBackgroundDrawable(transparente)
        setDimAmount(0.4f)
        val largura = min(ctx.resources.displayMetrics.widthPixels - px(48), px(400))
        setLayout(largura, WRAP)
    }
    return d
}

/** Campo: rótulo visível acima, caixa `superficie-2` de 48 sem borda; no foco, contorno de 2 em `foco`. */
fun Ui.campo(rotulo: String, valor: String, exemplo: String, senha: Boolean): Pair<View, EditText> {
    val raio = dimenF(R.dimen.geg_raio_campo)
    val edit = EditText(ctx).apply {
        setText(valor); hint = exemplo
        estilo(this, medium, R.dimen.geg_texto_corpo, R.color.geg_texto)
        setHintTextColor(cor(R.color.geg_texto_2))
        inputType = InputType.TYPE_CLASS_TEXT or (if (senha) InputType.TYPE_TEXT_VARIATION_PASSWORD else 0)
        typeface = medium
        minHeight = px(48)
        setPadding(px(16), 0, px(16), 0)
        isSingleLine = true
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), forma(cor(R.color.geg_superficie_2), raio).apply { setStroke(px(2), cor(R.color.geg_foco)) })
            addState(intArrayOf(), forma(cor(R.color.geg_superficie_2), raio))
        }
        id = View.generateViewId()
    }
    val caixa = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(ctx).apply {
            text = rotulo; estilo(this, bold, R.dimen.loja_texto_secao, R.color.geg_texto); labelFor = edit.id
        }, lp { bottomMargin = px(6) })
        addView(edit, lp())
    }
    return caixa to edit
}

/** Linha de seleção (56): título e meta à esquerda, Caixa à direita. A linha inteira é o alvo. */
fun Ui.linhaCaixa(titulo: String, meta: String?, marcado: Boolean, aoMudar: (Boolean) -> Unit): View {
    var on = marcado
    val caixa = View(ctx).decorativo()
    fun pintar() {
        val raio = px(6).toFloat()
        caixa.background = if (on) forma(cor(R.color.geg_primaria), raio)
        else GradientDrawable().apply { cornerRadius = raio; setStroke(px(2), cor(R.color.geg_borda_controle)) }
        caixa.foreground = if (on) Glifo(Icones.CHECK, cor(R.color.geg_sobre_primaria), px(20), 3f) else null
    }
    return LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dimen(R.dimen.geg_linha)
        setPadding(px(4), px(6), px(4), px(6))
        background = toque(null, cor(R.color.geg_texto), dimenF(R.dimen.geg_raio_campo))
        isFocusable = true
        addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(ctx).apply {
                text = titulo; estilo(this, bold, R.dimen.loja_texto_item, R.color.geg_texto)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            })
            if (meta != null) addView(TextView(ctx).apply {
                text = meta; estilo(this, medium, R.dimen.geg_texto_meta, R.color.geg_texto_2)
            }, lp { topMargin = px(2) })
        }, lp(0, WRAP, 1f))
        addView(caixa, lp(px(20), px(20)) { marginStart = px(12) })
        pintar()
        accessibilityDelegate = papel("android.widget.CheckBox", on)
        setOnClickListener {
            on = !on; pintar(); aoMudar(on)
            accessibilityDelegate = papel("android.widget.CheckBox", on)
            sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED)
        }
    }
}

/** ScrollView que não passa de `maximo` de altura (listas dentro do diálogo). */
class RolagemLimitada(ctx: Context, private val maximo: Int) : ScrollView(ctx) {
    override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(maximo, MeasureSpec.AT_MOST))
}

/** Coluna centralizada de largura máxima (telas largas: a lista não estica). */
class Coluna(ctx: Context, private val maximo: Int) : LinearLayout(ctx) {
    init { orientation = VERTICAL }
    override fun onMeasure(w: Int, h: Int) {
        val largura = MeasureSpec.getSize(w)
        super.onMeasure(if (largura > maximo) MeasureSpec.makeMeasureSpec(maximo, MeasureSpec.EXACTLY) else w, h)
    }
}
