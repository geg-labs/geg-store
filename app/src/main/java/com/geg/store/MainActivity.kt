package com.geg.store

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.Executors

/** Um app listado em apps.json. */
data class AppEntry(val name: String, val repo: String, val pkg: String = "", val icon: String = "")

/** Última release do GitHub que contém um .apk. */
data class Release(val tag: String, val publicUrl: String, val apiUrl: String, val size: Long)

/** Falha HTTP com o código, para a mensagem dizer o que fazer. */
class HttpErro(val codigo: Int) : RuntimeException("HTTP $codigo")

class MainActivity : Activity() {

    companion object {
        // Lista de apps buscada daqui (editar apps.json no GitHub não exige recompilar a loja).
        val OWNERS = listOf("geg-labs", "gabrielescorelguerra")
        const val SEM_APK = "Nenhuma release com APK"
        const val APPS_URL = "https://raw.githubusercontent.com/geg-labs/geg-store/main/apps.json"
    }

    private val ui by lazy { Ui(this) }
    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(4)
    private val apps = mutableListOf<AppEntry>()
    private val releases = mutableMapOf<String, Release?>()   // chave = repo; ausente = ainda buscando
    private val errors = mutableMapOf<String, String>()       // falha ao buscar a release
    private val downloadErrors = mutableMapOf<String, String>() // falha no último download
    private val icons = mutableMapOf<String, Drawable>()      // ícones baixados do repo
    private val iconTried = mutableSetOf<String>()
    private val progress = mutableMapOf<String, Long>()       // bytes baixados; -1 = preparando
    private val cancelados = mutableSetOf<String>()
    private var carregandoLista = true
    private var buscandoTudo = true                            // primeira busca após reload: esqueleto inteiro
    private val prefs by lazy { getSharedPreferences("store", MODE_PRIVATE) }
    private val token get() = prefs.getString("token", "").orEmpty()

    private lateinit var conteudo: LinearLayout
    /** Views da linha em download, para atualizar o progresso sem refazer a tela (mantém o foco do TalkBack). */
    private val linhas = mutableMapOf<String, Pair<TextView, ProgressoOnda>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val margem = ui.dimen(R.dimen.geg_margem)
        conteudo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(margem, 0, margem, ui.px(24)) }
        val pagina = Coluna(this, ui.px(600)).apply {
            addView(cabecalho())
            addView(conteudo)
        }
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            addView(FrameLayout(this@MainActivity).apply {
                addView(pagina, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER_HORIZONTAL))
            })
        })
        render()
        reload()
    }

    override fun onResume() {
        super.onResume()
        if (apps.isNotEmpty()) render() // reavalia o que foi instalado
    }

    override fun onDestroy() {
        super.onDestroy()
        pool.shutdownNow()
    }

    // ---------- cabeçalho ----------

    /** Cabeçalho neutro: logo com o gradiente da casa, título grande e ⋮; a cobrinha fica no canto, em `primaria`. */
    private fun cabecalho(): View {
        val margem = ui.dimen(R.dimen.geg_margem)
        return LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = Cobrinha(ui.cor(R.color.geg_primaria), PosicaoCobrinha.CANTO)
            setPadding(margem, ui.px(20), ui.px(4), ui.px(4))
            addView(ui.iconeApp(ui.px(40), ui.px(12).toFloat(), null, glifo = Icones.FLASK), lp(ui.px(40), ui.px(40)))
            addView(TextView(this@MainActivity).apply {
                text = "GEG Store"
                ui.estilo(this, ui.extra, R.dimen.loja_texto_titulo_grande, R.color.geg_texto)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                marcarTitulo()
            }, lp(0, WRAP, 1f) { marginStart = ui.px(12) })
            addView(ui.botaoIcone(Icones.MAIS_OPCOES, "Mais opções", traco = 3f) { abrirMenu(it) })
        }
    }

    private fun abrirMenu(ancora: View) = ui.menu(ancora, listOf(
        ItemMenu(Icones.REFRESH, "Buscar atualizações") { reload() },
        ItemMenu(Icones.PLUS, "Escolher apps") { pickApps() },
        ItemMenu(Icones.LOCK, "Token do GitHub") { askToken() },
    ))

    private fun askToken() {
        val (campo, edit) = ui.campo("Token", token, "github_pat_…", senha = true)
        ui.dialogo(
            "Token do GitHub",
            "Opcional. Só para repositórios privados (leitura de Contents).",
            campo,
            listOf(
                AcaoDialogo("Cancelar", false) {},
                AcaoDialogo("Salvar", true) {
                    prefs.edit().putString("token", edit.text.toString().trim()).apply(); reload()
                },
            ),
        ).show()
    }

    private fun pickApps() {
        Toast.makeText(this, "Carregando repositórios…", Toast.LENGTH_SHORT).show()
        pool.execute {
            try {
                // com token: tudo que o usuário acessa (inclui privados e da organização); sem token: repos públicos de cada dono
                val names = mutableSetOf<String>()
                val urls = if (token.isNotEmpty())
                    listOf("https://api.github.com/user/repos?affiliation=owner,collaborator,organization_member&per_page=100")
                else OWNERS.map { "https://api.github.com/users/$it/repos?per_page=100" }
                for (base in urls) {
                    for (page in 1..3) {
                        val arr = JSONArray(httpText("$base&page=$page", token.ifEmpty { null }))
                        for (i in 0 until arr.length()) names.add(arr.getJSONObject(i).getString("full_name"))
                        if (arr.length() < 100) break
                    }
                }
                val fixed = apps.filter { a -> prefs.getStringSet("selected", emptySet())?.contains(a.repo) != true }.map { it.repo }.toSet()
                // os do apps.json sempre aparecem; a lista mostra só o que dá para ligar/desligar
                val repos = names.filter { n -> OWNERS.any { n.startsWith("$it/") } && n !in fixed }.sorted()
                val sel = prefs.getStringSet("selected", emptySet()).orEmpty().toMutableSet()
                main.post { if (!isFinishing) mostrarEscolha(repos, sel) }
            } catch (e: Exception) {
                main.post { Toast.makeText(this, mensagemErro(e), Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun mostrarEscolha(repos: List<String>, sel: MutableSet<String>) {
        val lista = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (repos.isEmpty()) addView(TextView(this@MainActivity).apply {
                text = "Nenhum outro repositório encontrado."
                ui.estilo(this, ui.medium, R.dimen.geg_texto_corpo, R.color.geg_texto_2)
            })
            for (r in repos) addView(ui.linhaCaixa(r.substringAfter('/'), r.substringBefore('/'), r in sel) { on ->
                if (on) sel.add(r) else sel.remove(r)
            })
        }
        val rolagem = RolagemLimitada(this, ui.px(360)).apply { addView(lista) }
        ui.dialogo(
            "Quais apps mostrar?",
            "Os apps do apps.json aparecem sempre.",
            rolagem,
            listOf(
                AcaoDialogo("Cancelar", false) {},
                AcaoDialogo("Salvar", true) { prefs.edit().putStringSet("selected", sel.toSet()).apply(); reload() },
            ),
        ).show()
    }

    // ---------- carregamento ----------

    private fun reload() {
        errors.clear()
        releases.clear()
        carregandoLista = true
        buscandoTudo = true
        render()
        pool.execute {
            val list = try {
                parseApps(httpText(APPS_URL, null))
            } catch (e: Exception) {
                parseApps(assets.open("apps.json").bufferedReader().readText())
            }
            val chosen = prefs.getStringSet("selected", emptySet()).orEmpty()
                .filter { r -> list.none { it.repo == r } }.sorted()
                .map { AppEntry(it.substringAfter('/'), it) }
            val all = list + chosen
            main.post { apps.clear(); apps.addAll(all); carregandoLista = false; render() }
            all.forEach { app -> pool.execute { fetchRelease(app) } }
        }
    }

    private fun parseApps(json: String): List<AppEntry> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            AppEntry(o.getString("name"), o.getString("repo"), o.optString("package"), o.optString("icon"))
        }
    }

    private fun fetchRelease(app: AppEntry) {
        try {
            val arr = JSONArray(httpText("https://api.github.com/repos/${app.repo}/releases?per_page=10", token.ifEmpty { null }))
            var found: Release? = null
            for (i in 0 until arr.length()) {            // a mais recente que tenha .apk
                val r = arr.getJSONObject(i)
                if (r.optBoolean("draft")) continue
                val assets = r.getJSONArray("assets")
                for (j in 0 until assets.length()) {
                    val a: JSONObject = assets.getJSONObject(j)
                    if (a.getString("name").endsWith(".apk")) {
                        found = Release(r.getString("tag_name"), a.getString("browser_download_url"), a.getString("url"), a.optLong("size"))
                        break
                    }
                }
                if (found != null) break
            }
            main.post {
                releases[app.repo] = found
                errors.remove(app.repo)
                loadRemoteIcon(app)
                if (found == null) errors[app.repo] = SEM_APK
                render()
            }
        } catch (e: Exception) {
            main.post { releases[app.repo] = null; errors[app.repo] = mensagemErro(e); render() }
        }
    }

    /** Erros no formato `O que houve · o que fazer`. */
    private fun mensagemErro(e: Exception): String = when {
        e is HttpErro && e.codigo == 401 -> "Token recusado · troque o token"
        e is HttpErro && e.codigo == 403 -> "Limite do GitHub atingido · tente mais tarde"
        e is HttpErro && e.codigo == 404 -> "Repositório não encontrado · confira o token"
        e is UnknownHostException -> "Sem internet · tente de novo"
        e is IOException -> "Conexão interrompida · tente de novo"
        else -> "Falha inesperada · tente de novo"
    }

    // ---------- HTTP ----------

    /** Segue redirects manualmente; o token só é enviado para api.github.com. */
    private fun open(url: String, auth: String?, accept: String?): HttpURLConnection {
        var u = url
        repeat(8) {
            val c = URL(u).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15000; c.readTimeout = 30000
            c.setRequestProperty("User-Agent", "geg-store")
            if (accept != null) c.setRequestProperty("Accept", accept)
            if (auth != null && URL(u).host == "api.github.com") c.setRequestProperty("Authorization", "Bearer $auth")
            val code = c.responseCode
            if (code in 300..399) {
                u = URL(URL(u), c.getHeaderField("Location")).toString(); c.disconnect()
            } else {
                if (code !in 200..299) throw HttpErro(code)
                return c
            }
        }
        throw IOException("redirects demais")
    }

    private fun httpText(url: String, auth: String?): String =
        open(url, auth, "application/vnd.github+json").inputStream.bufferedReader().use { it.readText() }

    // ---------- instalação ----------

    /** package do apps.json, ou o que a loja aprendeu ao baixar o APK. */
    private fun pkgOf(app: AppEntry) = app.pkg.ifEmpty { prefs.getString("pkg_${app.repo}", "").orEmpty() }

    private fun installedInfo(pkg: String) = if (pkg.isEmpty()) null else try {
        packageManager.getPackageInfo(pkg, 0)
    } catch (e: PackageManager.NameNotFoundException) { null }

    private fun state(app: AppEntry): String {
        val rel = releases[app.repo] ?: return "none"
        val info = installedInfo(pkgOf(app)) ?: return "install"
        // confirma instalação pendente (o usuário concluiu o instalador)
        prefs.getString("pending_${app.repo}", null)?.let { p ->
            val (tag, t) = p.split("|")
            if (info.lastUpdateTime > t.toLong()) {
                prefs.edit().putString("tag_${app.repo}", tag).remove("pending_${app.repo}").apply()
            }
        }
        val v = info.versionName.orEmpty()
        val same = v == rel.tag || v == rel.tag.removePrefix("v") || prefs.getString("tag_${app.repo}", null) == rel.tag
        return if (same) "ok" else "update"
    }

    private fun download(app: AppEntry) {
        val rel = releases[app.repo] ?: return
        if (!packageManager.canRequestPackageInstalls()) {
            Toast.makeText(this, "Permita instalar apps desta fonte e toque de novo", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        downloadErrors.remove(app.repo)
        cancelados.remove(app.repo)
        progress[app.repo] = -1; render()
        pool.execute {
            val dir = File(cacheDir, "apks").apply { mkdirs() }
            val out = File(dir, app.repo.replace("/", "_") + ".apk")
            try {
                out.delete()
                val t = token.ifEmpty { null }
                val c = if (t != null) open(rel.apiUrl, t, "application/octet-stream") else open(rel.publicUrl, null, null)
                val total = if (c.contentLengthLong > 0) c.contentLengthLong else rel.size
                var done = 0L; var last = -2
                c.inputStream.use { inp ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            if (app.repo in cancelados) throw InterruptedException()
                            val n = inp.read(buf); if (n < 0) break
                            o.write(buf, 0, n); done += n
                            val pct = if (total > 0) (done * 100 / total).toInt() else -1
                            if (pct != last) { last = pct; val d = done; main.post { progresso(app, d, total) } }
                        }
                    }
                }
                packageManager.getPackageArchiveInfo(out.path, 0)?.packageName?.let {
                    prefs.edit().putString("pkg_${app.repo}", it).apply()
                }
                main.post { progress.remove(app.repo); render(); install(app, rel, out) }
            } catch (e: InterruptedException) {
                out.delete()
                main.post { progress.remove(app.repo); cancelados.remove(app.repo); render() }
            } catch (e: Exception) {
                out.delete()
                main.post { progress.remove(app.repo); downloadErrors[app.repo] = mensagemErro(e); render() }
            }
        }
    }

    private fun cancelar(app: AppEntry) {
        cancelados.add(app.repo)
    }

    private fun install(app: AppEntry, rel: Release, file: File) {
        val last = installedInfo(pkgOf(app))?.lastUpdateTime ?: 0L
        prefs.edit().putString("pending_${app.repo}", "${rel.tag}|$last").apply()
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }

    private fun repetirBusca(app: AppEntry) {
        errors.remove(app.repo); releases.remove(app.repo); render()
        pool.execute { fetchRelease(app) }
    }

    /** Tenta o icon do apps.json, senão icon.png na raiz do repo (público). Falhou → ícone reserva da casa. */
    private fun loadRemoteIcon(app: AppEntry) {
        if (!iconTried.add(app.repo)) return
        pool.execute {
            val urls = listOfNotNull(app.icon.ifEmpty { null }, "https://raw.githubusercontent.com/${app.repo}/HEAD/icon.png")
            for (u in urls) {
                try {
                    val bmp = open(u, null, null).inputStream.use { BitmapFactory.decodeStream(it) } ?: continue
                    main.post { icons[app.repo] = BitmapDrawable(resources, bmp); render() }
                    return@execute
                } catch (e: Exception) { /* tenta o próximo */ }
            }
        }
    }

    // ---------- tela ----------

    private enum class Secao(val titulo: String) {
        ATUALIZAR("Atualizações"), INSTALAR("Para instalar"), EM_DIA("Em dia"), PROBLEMA("Indisponíveis")
    }

    private fun secaoDe(app: AppEntry) = when {
        errors.containsKey(app.repo) -> Secao.PROBLEMA
        else -> when (state(app)) { "update" -> Secao.ATUALIZAR; "install" -> Secao.INSTALAR; "ok" -> Secao.EM_DIA; else -> Secao.PROBLEMA }
    }

    /**
     * Lista editorial agrupada pelo que há para fazer: Atualizações, Para instalar, Em dia, Indisponíveis.
     * Estados da tela: carregando (esqueleto com o formato das linhas), vazio, erro geral e pronto.
     */
    private fun render() {
        if (!::conteudo.isInitialized) return
        conteudo.removeAllViews()
        linhas.clear()
        val pendentes = apps.filter { !releases.containsKey(it.repo) }
        if (pendentes.isEmpty() && !carregandoLista) buscandoTudo = false
        when {
            carregandoLista || (buscandoTudo && pendentes.isNotEmpty()) ->
                conteudo.addView(esqueleto(apps.size.coerceIn(3, 6)), lp { topMargin = ui.px(16) })
            apps.isEmpty() -> conteudo.addView(
                ui.vazio("Nenhum app na lista", "Escolha os repositórios que a loja deve acompanhar.",
                    ui.botao("Escolher apps", Icones.PLUS, Enfase.TONAL) { pickApps() }),
                lp { topMargin = ui.px(16) })
            // tudo falhou pelo mesmo motivo (rede, limite, token): um alerta só, em vez de N linhas iguais
            apps.all { errors[it.repo] != null && errors[it.repo] == errors[apps[0].repo] } && errors[apps[0].repo] != SEM_APK -> {
                val titulo = errors[apps[0].repo].orEmpty().substringBefore(" · ")
                conteudo.addView(ui.alertaErro(titulo, "Não deu para buscar as versões no GitHub.",
                    ui.botao("Tentar de novo", Icones.REFRESH, Enfase.SOBRE_ERRO) { reload() }),
                    lp { topMargin = ui.px(16) })
            }
            else -> {
                val porSecao = apps.filter { releases.containsKey(it.repo) }.groupBy { secaoDe(it) }
                for (s in Secao.values()) {
                    val lista = porSecao[s] ?: continue
                    conteudo.addView(ui.tituloSecao(s.titulo))
                    val recuo = ui.dimen(R.dimen.geg_margem) + ui.dimen(R.dimen.loja_icone_app) + ui.px(14)
                    conteudo.addView(ui.grupo(lista.map { linha(it, s) }, recuo))
                }
                // nova tentativa de um app só: a linha volta quando a resposta chegar
                if (pendentes.isNotEmpty()) conteudo.addView(esqueleto(pendentes.size), lp { topMargin = ui.px(16) })
            }
        }
    }

    private fun esqueleto(n: Int): View {
        val icone = ui.dimen(R.dimen.loja_icone_app)
        val linhas = (0 until n).map { i ->
            LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(ui.dimen(R.dimen.geg_margem), ui.px(14), ui.dimen(R.dimen.geg_margem), ui.px(14))
                addView(View(this@MainActivity).apply {
                    background = ui.forma(ui.cor(R.color.geg_esqueleto), ui.dimenF(R.dimen.loja_raio_icone_app))
                }, lp(icone, icone) { marginEnd = ui.px(14) })
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(ui.barraEsqueleto(ui.px(if (i % 2 == 0) 120 else 96), ui.px(12)))
                    addView(ui.barraEsqueleto(ui.px(72), ui.px(10)).apply { (layoutParams as LinearLayout.LayoutParams).topMargin = ui.px(8) })
                }, lp(0, WRAP, 1f))
            }
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(ui.grupo(linhas, ui.dimen(R.dimen.geg_margem) + icone + ui.px(14)))
            contentDescription = "Buscando versões"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            ui.pulsar(this)
        }
    }

    private fun tamanho(bytes: Long): String {
        val mb = bytes / 1_048_576.0
        return if (mb >= 0.1) String.format(Locale("pt", "BR"), "%.1f MB", mb) else "${maxOf(1, bytes / 1024)} KB"
    }

    /** Linha do app: ícone 52 · nome e meta · ação. A seção já diz o estado; a meta diz versão e tamanho. */
    private fun linha(app: AppEntry, secao: Secao): View {
        val rel = releases[app.repo]
        val baixando = progress[app.repo]
        val falhaDownload = downloadErrors[app.repo]
        val instalada = installedInfo(pkgOf(app))?.versionName

        val real: Drawable? = try { packageManager.getApplicationIcon(pkgOf(app).ifEmpty { "-" }) }
            catch (e: Exception) { icons[app.repo] }
        val icone = ui.dimen(R.dimen.loja_icone_app)

        val meta = TextView(this).apply {
            ui.estilo(this, ui.medium, R.dimen.geg_texto_meta, R.color.geg_texto_2)
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }
        val erro = errors[app.repo] ?: falhaDownload
        when {
            baixando != null -> meta.text = textoProgresso(baixando, rel?.size ?: 0)
            erro != null -> {
                meta.text = erro
                meta.setTextColor(ui.cor(R.color.geg_erro))
                meta.setCompoundDrawablesRelativeWithIntrinsicBounds(Glifo(Icones.ALERTA, ui.cor(R.color.geg_erro), ui.px(14)), null, null, null)
                meta.compoundDrawablePadding = ui.px(4)
            }
            rel != null -> meta.text = when (secao) {
                Secao.ATUALIZAR -> "${instalada ?: "?"} → ${rel.tag} · ${tamanho(rel.size)}"
                Secao.INSTALAR -> "${rel.tag} · ${tamanho(rel.size)}"
                else -> rel.tag
            }
        }

        val textos = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = app.name
                ui.estilo(this, ui.bold, R.dimen.loja_texto_item, R.color.geg_texto)
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            })
            addView(meta, lp { topMargin = ui.px(4) })
            if (baixando != null) {
                val onda = ProgressoOnda(this@MainActivity, ui).apply { valor = fracao(baixando, rel?.size ?: 0) }
                addView(onda, lp { topMargin = ui.px(6) })
                linhas[app.repo] = meta to onda
                meta.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
        }

        val acao: View? = when {
            baixando != null -> ui.botao("Cancelar", Icones.X, Enfase.NEUTRO) { cancelar(app) }
            errors.containsKey(app.repo) && rel == null && errors[app.repo] != SEM_APK ->
                ui.botao("Repetir", Icones.REFRESH, Enfase.ERRO) { repetirBusca(app) }
            falhaDownload != null -> ui.botao("Repetir", Icones.REFRESH, Enfase.ERRO) { download(app) }
            secao == Secao.ATUALIZAR -> ui.botao("Atualizar", Icones.UPLOAD, Enfase.PRIMARIA) { download(app) }
            secao == Secao.INSTALAR -> ui.botao("Baixar", Icones.DOWNLOAD, Enfase.TONAL) { download(app) }
            else -> null
        }
        acao?.contentDescription = acao?.let { "${(it as TextView).text} ${app.name}" }

        return LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = ui.px(80)
            setPadding(ui.dimen(R.dimen.geg_margem), ui.px(14), ui.px(if (acao != null) 12 else 16), ui.px(14))
            addView(ui.iconeApp(icone, ui.dimenF(R.dimen.loja_raio_icone_app), real, inicial = app.name.firstOrNull()?.uppercase()),
                lp(icone, icone) { marginEnd = ui.px(14) })
            addView(textos, lp(0, WRAP, 1f))
            if (acao != null) addView(acao, lp(WRAP) { marginStart = ui.px(10) })
        }
    }

    private fun fracao(feito: Long, total: Long): Float? = if (feito < 0 || total <= 0) null else feito.toFloat() / total

    private fun textoProgresso(feito: Long, total: Long): String = when {
        feito < 0 -> "Preparando…"
        total > 0 -> "${(feito * 100 / total).toInt()}% · ${tamanho(feito)} de ${tamanho(total)}"
        else -> "Baixando · ${tamanho(feito)}"
    }

    /** Atualiza só a linha em download (sem refazer a lista). */
    private fun progresso(app: AppEntry, feito: Long, total: Long) {
        if (progress[app.repo] == null) return // cancelado ou terminou
        progress[app.repo] = feito
        val (meta, onda) = linhas[app.repo] ?: return render()
        meta.text = textoProgresso(feito, total)
        onda.valor = fracao(feito, total)
    }
}
