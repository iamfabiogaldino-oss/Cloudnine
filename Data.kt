package com.fabio.cloudnine

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

// ---------------------------------------------------------------------------
// Modelos
// ---------------------------------------------------------------------------

enum class Tipo(val rotulo: String) {
    FILME("Filmes"),
    SERIE("Séries"),
    AO_VIVO("Ao vivo")
}

data class ListaConfig(
    val id: String,
    val nome: String,
    val tipo: String, // "m3u" ou "xtream"
    val url: String = "",
    val servidor: String = "",
    val usuario: String = "",
    val senha: String = ""
)

data class Episodio(
    val id: String,
    val titulo: String,
    val temporada: Int,
    val numero: Int,
    val url: String,
    val capa: String = "",
    val sinopse: String = ""
)

data class Item(
    val id: String,
    val listaId: String,
    val listaNome: String,
    val tipo: Tipo,
    val titulo: String,
    val categoria: String,
    val capa: String = "",
    val fundo: String = "",
    val sinopse: String = "",
    val elenco: String = "",
    val direcao: String = "",
    val genero: String = "",
    val ano: String = "",
    val nota: Double? = null,
    val url: String = "",
    val serieId: String = "",
    val adicionadoEm: Long = 0L,
    val episodios: List<Episodio> = emptyList()
) {
    /** Selo só quando a própria lista marca no nome ou na categoria. */
    val audio: String?
        get() = detectarAudio(titulo, categoria)

    val tituloLimpo: String
        get() = limparTitulo(titulo)

    /** Chave para achar o mesmo conteúdo (mesma versão) em outra lista. */
    val chaveServidor: String
        get() = normalizar(tituloLimpo) + "|" + tipo.name + "|" + (audio ?: "")
}

data class Progresso(
    val itemId: String,
    val episodioId: String = "",
    val temporada: Int = 0,
    val numero: Int = 0,
    val posicaoMs: Long = 0L,
    val duracaoMs: Long = 0L,
    val atualizadoEm: Long = 0L
) {
    val fracao: Float
        get() = if (duracaoMs > 0) (posicaoMs.toFloat() / duracaoMs).coerceIn(0f, 1f) else 0f
}

fun normalizar(s: String): String =
    s.lowercase()
        .replace(Regex("[áàâã]"), "a").replace(Regex("[éèê]"), "e")
        .replace(Regex("[íìî]"), "i").replace(Regex("[óòôõ]"), "o")
        .replace(Regex("[úùû]"), "u").replace("ç", "c")
        .replace(Regex("[^a-z0-9 ]"), " ")
        .replace(Regex("\\s+"), " ").trim()

fun detectarAudio(titulo: String, categoria: String): String? {
    fun marcacao(texto: String): String? {
        val t = " " + normalizar(texto) + " "
        return when {
            t.contains(" dual ") || t.contains("dual audio") -> "Dual Áudio"
            t.contains(" dublado") || t.contains(" dublada") || t.contains(" dub ") -> "Dublado"
            t.contains(" legendado") || t.contains(" legendada") || t.contains(" leg ") -> "Legendado"
            else -> null
        }
    }
    // O nome manda; a categoria só completa quando o nome não marca nada.
    return marcacao(titulo) ?: marcacao(categoria)
}

fun limparTitulo(titulo: String): String {
    var t = titulo
    t = t.replace(Regex("(?i)\\b(dublado|dublada|legendado|legendada|dual\\s*áudio|dual\\s*audio)\\b"), "")
    t = t.replace(Regex("\\[.*?]"), "").replace(Regex("\\(\\s*\\)"), "")
    t = t.replace(Regex("\\s{2,}"), " ").trim().trim('-', '|', '·', ' ')
    return t.ifBlank { titulo.trim() }
}

private fun md5(s: String): String =
    MessageDigest.getInstance("MD5").digest(s.toByteArray())
        .joinToString("") { "%02x".format(it) }

// ---------------------------------------------------------------------------
// Guardado no aparelho (listas, favoritos, progresso, perfis, tema, cache)
// ---------------------------------------------------------------------------

class Guardado(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("cloudnine", Context.MODE_PRIVATE)
    private val arquivoCache = File(context.filesDir, "catalogo.json")

    var temaClaro: Boolean
        get() = prefs.getBoolean("tema_claro", false)
        set(v) = prefs.edit().putBoolean("tema_claro", v).apply()

    var chaveTmdb: String
        get() = prefs.getString("tmdb_chave", "") ?: ""
        set(v) = prefs.edit().putString("tmdb_chave", v.trim()).apply()

    var perfilAtual: String
        get() = prefs.getString("perfil", "Principal") ?: "Principal"
        set(v) = prefs.edit().putString("perfil", v).apply()

    fun perfis(): List<String> {
        val salvos = prefs.getStringSet("perfis", setOf("Principal")) ?: setOf("Principal")
        return (salvos + perfilAtual).distinct().sorted()
    }

    fun adicionarPerfil(nome: String) {
        val limpo = nome.trim()
        if (limpo.isEmpty()) return
        prefs.edit().putStringSet("perfis", (perfis() + limpo).toSet()).apply()
        perfilAtual = limpo
    }

    fun listas(): List<ListaConfig> {
        val bruto = prefs.getString("listas", "[]") ?: "[]"
        val arr = runCatching { JSONArray(bruto) }.getOrElse { JSONArray() }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            ListaConfig(
                id = o.optString("id"),
                nome = o.optString("nome"),
                tipo = o.optString("tipo"),
                url = o.optString("url"),
                servidor = o.optString("servidor"),
                usuario = o.optString("usuario"),
                senha = o.optString("senha")
            )
        }.filter { it.id.isNotEmpty() }
    }

    fun salvarListas(listas: List<ListaConfig>) {
        val arr = JSONArray()
        listas.forEach { l ->
            arr.put(
                JSONObject()
                    .put("id", l.id).put("nome", l.nome).put("tipo", l.tipo)
                    .put("url", l.url).put("servidor", l.servidor)
                    .put("usuario", l.usuario).put("senha", l.senha)
            )
        }
        prefs.edit().putString("listas", arr.toString()).apply()
    }

    fun favoritos(): Set<String> =
        prefs.getStringSet("favoritos_$perfilAtual", emptySet()) ?: emptySet()

    fun alternarFavorito(itemId: String): Boolean {
        val atuais = favoritos().toMutableSet()
        val virou = if (atuais.contains(itemId)) {
            atuais.remove(itemId); false
        } else {
            atuais.add(itemId); true
        }
        prefs.edit().putStringSet("favoritos_$perfilAtual", atuais).apply()
        return virou
    }

    fun progressos(): Map<String, Progresso> {
        val bruto = prefs.getString("progresso_$perfilAtual", "{}") ?: "{}"
        val obj = runCatching { JSONObject(bruto) }.getOrElse { JSONObject() }
        val mapa = mutableMapOf<String, Progresso>()
        obj.keys().forEach { chave ->
            val o = obj.optJSONObject(chave) ?: return@forEach
            mapa[chave] = Progresso(
                itemId = o.optString("item"),
                episodioId = o.optString("ep"),
                temporada = o.optInt("temp"),
                numero = o.optInt("num"),
                posicaoMs = o.optLong("pos"),
                duracaoMs = o.optLong("dur"),
                atualizadoEm = o.optLong("em")
            )
        }
        return mapa
    }

    fun salvarProgresso(p: Progresso) {
        val atuais = progressos().toMutableMap()
        // Terminou (passou de 95%): sai do Continuar assistindo.
        if (p.duracaoMs > 0 && p.posicaoMs > p.duracaoMs * 0.95) {
            atuais.remove(p.itemId)
        } else if (p.posicaoMs > 5_000) {
            atuais[p.itemId] = p
        } else {
            return
        }
        val obj = JSONObject()
        atuais.values.forEach { x ->
            obj.put(
                x.itemId,
                JSONObject().put("item", x.itemId).put("ep", x.episodioId)
                    .put("temp", x.temporada).put("num", x.numero)
                    .put("pos", x.posicaoMs).put("dur", x.duracaoMs)
                    .put("em", x.atualizadoEm)
            )
        }
        prefs.edit().putString("progresso_$perfilAtual", obj.toString()).apply()
    }

    fun removerProgresso(itemId: String) {
        val atuais = progressos().toMutableMap()
        atuais.remove(itemId)
        val obj = JSONObject()
        atuais.values.forEach { x ->
            obj.put(
                x.itemId,
                JSONObject().put("item", x.itemId).put("ep", x.episodioId)
                    .put("temp", x.temporada).put("num", x.numero)
                    .put("pos", x.posicaoMs).put("dur", x.duracaoMs)
                    .put("em", x.atualizadoEm)
            )
        }
        prefs.edit().putString("progresso_$perfilAtual", obj.toString()).apply()
    }

    // Cache do catálogo: abre direto do salvo, sem baixar a lista toda vez.
    fun salvarCatalogo(itens: List<Item>) {
        val arr = JSONArray()
        itens.forEach { item ->
            val eps = JSONArray()
            item.episodios.forEach { e ->
                eps.put(
                    JSONObject().put("id", e.id).put("t", e.titulo)
                        .put("temp", e.temporada).put("num", e.numero)
                        .put("url", e.url).put("capa", e.capa).put("sin", e.sinopse)
                )
            }
            arr.put(
                JSONObject()
                    .put("id", item.id).put("lista", item.listaId)
                    .put("listaNome", item.listaNome).put("tipo", item.tipo.name)
                    .put("titulo", item.titulo).put("cat", item.categoria)
                    .put("capa", item.capa).put("fundo", item.fundo)
                    .put("sin", item.sinopse).put("elenco", item.elenco)
                    .put("direcao", item.direcao).put("genero", item.genero)
                    .put("ano", item.ano)
                    .put("nota", item.nota ?: JSONObject.NULL)
                    .put("url", item.url).put("serie", item.serieId)
                    .put("add", item.adicionadoEm).put("eps", eps)
            )
        }
        val raiz = JSONObject()
            .put("salvoEm", System.currentTimeMillis())
            .put("itens", arr)
        runCatching { arquivoCache.writeText(raiz.toString()) }
    }

    /** Devolve (itens, quando foi salvo) ou null se não houver cache. */
    fun lerCatalogo(): Pair<List<Item>, Long>? {
        if (!arquivoCache.exists()) return null
        val raiz = runCatching { JSONObject(arquivoCache.readText()) }.getOrNull() ?: return null
        val arr = raiz.optJSONArray("itens") ?: return null
        val itens = mutableListOf<Item>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val epsArr = o.optJSONArray("eps") ?: JSONArray()
            val eps = (0 until epsArr.length()).mapNotNull { j ->
                val e = epsArr.optJSONObject(j) ?: return@mapNotNull null
                Episodio(
                    id = e.optString("id"), titulo = e.optString("t"),
                    temporada = e.optInt("temp"), numero = e.optInt("num"),
                    url = e.optString("url"), capa = e.optString("capa"),
                    sinopse = e.optString("sin")
                )
            }
            itens.add(
                Item(
                    id = o.optString("id"), listaId = o.optString("lista"),
                    listaNome = o.optString("listaNome"),
                    tipo = runCatching { Tipo.valueOf(o.optString("tipo")) }
                        .getOrDefault(Tipo.FILME),
                    titulo = o.optString("titulo"), categoria = o.optString("cat"),
                    capa = o.optString("capa"), fundo = o.optString("fundo"),
                    sinopse = o.optString("sin"), elenco = o.optString("elenco"),
                    direcao = o.optString("direcao"), genero = o.optString("genero"),
                    ano = o.optString("ano"),
                    nota = if (o.isNull("nota")) null else o.optDouble("nota").takeIf { it > 0 },
                    url = o.optString("url"), serieId = o.optString("serie"),
                    adicionadoEm = o.optLong("add"), episodios = eps
                )
            )
        }
        return itens to raiz.optLong("salvoEm")
    }

    fun apagarCatalogo() {
        runCatching { arquivoCache.delete() }
    }
}

// ---------------------------------------------------------------------------
// Rede
// ---------------------------------------------------------------------------

object Rede {
    fun baixarTexto(url: String, limiteBytes: Int = 64 * 1024 * 1024): String {
        val conexao = URL(url).openConnection() as HttpURLConnection
        conexao.connectTimeout = 20_000
        conexao.readTimeout = 60_000
        conexao.instanceFollowRedirects = true
        conexao.setRequestProperty("User-Agent", "Cloudnine/1.0 (Android TV)")
        conexao.inputStream.use { entrada ->
            val buffer = ByteArray(64 * 1024)
            val saida = java.io.ByteArrayOutputStream()
            while (true) {
                val lidos = entrada.read(buffer)
                if (lidos < 0) break
                saida.write(buffer, 0, lidos)
                if (saida.size() > limiteBytes) break
            }
            return saida.toString(Charsets.UTF_8.name())
        }
    }

    fun baixarJson(url: String): Any? {
        val texto = baixarTexto(url).trim()
        return when {
            texto.startsWith("[") -> JSONArray(texto)
            texto.startsWith("{") -> JSONObject(texto)
            else -> null
        }
    }
}

private fun codificar(s: String): String =
    URLEncoder.encode(s, "UTF-8").replace("+", "%20")

// ---------------------------------------------------------------------------
// Carregamento das listas (M3U e Xtream)
// ---------------------------------------------------------------------------

object Listas {

    fun carregarTodas(listas: List<ListaConfig>): Pair<List<Item>, List<String>> {
        val itens = mutableListOf<Item>()
        val erros = mutableListOf<String>()
        listas.forEach { lista ->
            runCatching {
                itens.addAll(
                    if (lista.tipo == "xtream") carregarXtream(lista) else carregarM3u(lista)
                )
            }.onFailure {
                erros.add("Não consegui carregar a lista “${lista.nome}”.")
            }
        }
        return itens to erros
    }

    // ---- M3U ------------------------------------------------------------

    private fun carregarM3u(lista: ListaConfig): List<Item> {
        val texto = Rede.baixarTexto(lista.url)
        val linhas = texto.lineSequence().iterator()
        val brutos = mutableListOf<Item>()
        var titulo = ""
        var capa = ""
        var categoria = ""
        while (linhas.hasNext()) {
            val linha = linhas.next().trim()
            when {
                linha.startsWith("#EXTINF") -> {
                    capa = Regex("""tvg-logo="([^"]*)"""").find(linha)?.groupValues?.get(1) ?: ""
                    categoria = Regex("""group-title="([^"]*)"""").find(linha)?.groupValues?.get(1) ?: ""
                    titulo = linha.substringAfterLast(",").trim()
                }
                linha.startsWith("#EXTGRP:") -> categoria = linha.removePrefix("#EXTGRP:").trim()
                linha.isNotEmpty() && !linha.startsWith("#") && titulo.isNotEmpty() -> {
                    val url = linha
                    val tipo = classificar(url, categoria)
                    brutos.add(
                        Item(
                            id = lista.id + "|" + md5(url),
                            listaId = lista.id,
                            listaNome = lista.nome,
                            tipo = tipo,
                            titulo = titulo,
                            categoria = categoria.ifBlank { "Sem categoria" },
                            capa = capa,
                            url = url
                        )
                    )
                    titulo = ""; capa = ""
                }
            }
        }
        return agruparEpisodiosM3u(brutos)
    }

    private fun classificar(url: String, categoria: String): Tipo {
        val u = url.lowercase()
        val c = normalizar(categoria)
        return when {
            u.contains("/series/") || c.contains("serie") -> Tipo.SERIE
            u.contains("/movie/") || c.contains("filme") || c.contains("movie") ||
                c.contains("cinema") -> Tipo.FILME
            else -> Tipo.AO_VIVO
        }
    }

    /**
     * No M3U, cada episódio costuma vir como uma linha ("Série S01E02").
     * Junta os episódios da MESMA série e da MESMA versão num card só —
     * dublado e legendado continuam cards separados, como a lista traz.
     */
    private fun agruparEpisodiosM3u(brutos: List<Item>): List<Item> {
        val padrao = Regex("""(?i)^(.*?)[\s._-]*S(\d{1,2})[\s._-]*E(\d{1,3})\b""")
        val series = linkedMapOf<String, Item>()
        val resultado = mutableListOf<Item>()
        brutos.forEach { item ->
            if (item.tipo != Tipo.SERIE) {
                resultado.add(item)
                return@forEach
            }
            val achado = padrao.find(item.titulo)
            if (achado == null) {
                // Série sem padrão de episódio: o próprio item é o episódio único.
                resultado.add(
                    item.copy(
                        episodios = listOf(
                            Episodio(item.id, item.tituloLimpo, 1, 1, item.url, item.capa)
                        )
                    )
                )
                return@forEach
            }
            val nomeSerie = achado.groupValues[1].trim().trim('-', '|', ' ')
            val temporada = achado.groupValues[2].toIntOrNull() ?: 1
            val numero = achado.groupValues[3].toIntOrNull() ?: 1
            val chave = item.listaId + "|" + normalizar(nomeSerie) + "|" +
                (detectarAudio(item.titulo, item.categoria) ?: "")
            val episodio = Episodio(
                id = item.id,
                titulo = "Temporada $temporada · Episódio $numero",
                temporada = temporada,
                numero = numero,
                url = item.url,
                capa = item.capa
            )
            val existente = series[chave]
            if (existente == null) {
                val nova = item.copy(
                    id = item.listaId + "|serie|" + md5(chave),
                    titulo = nomeSerie.ifBlank { item.titulo },
                    episodios = listOf(episodio)
                )
                series[chave] = nova
                resultado.add(nova)
            } else {
                val atualizada = existente.copy(
                    episodios = (existente.episodios + episodio)
                        .distinctBy { it.temporada to it.numero }
                        .sortedWith(compareBy({ it.temporada }, { it.numero }))
                )
                series[chave] = atualizada
                val pos = resultado.indexOfFirst { it.id == existente.id }
                if (pos >= 0) resultado[pos] = atualizada
            }
        }
        return resultado
    }

    // ---- Xtream ---------------------------------------------------------

    private fun apiXtream(lista: ListaConfig, acao: String, extra: String = ""): String {
        val base = lista.servidor.trim().trimEnd('/')
        return "$base/player_api.php?username=${codificar(lista.usuario)}" +
            "&password=${codificar(lista.senha)}&action=$acao$extra"
    }

    private fun urlStream(lista: ListaConfig, pasta: String, id: String, ext: String): String {
        val base = lista.servidor.trim().trimEnd('/')
        return "$base/$pasta/${codificar(lista.usuario)}/${codificar(lista.senha)}/$id.$ext"
    }

    private fun categoriasXtream(lista: ListaConfig, acao: String): Map<String, String> {
        val arr = Rede.baixarJson(apiXtream(lista, acao)) as? JSONArray ?: return emptyMap()
        val mapa = mutableMapOf<String, String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            mapa[o.optString("category_id")] = o.optString("category_name")
        }
        return mapa
    }

    private fun notaReal(bruta: String): Double? {
        val valor = bruta.toDoubleOrNull() ?: return null
        // Painel Xtream manda 10 como padrão em tudo; isso não é nota de verdade.
        return valor.takeIf { it > 0.0 && it < 10.0 }
    }

    private fun carregarXtream(lista: ListaConfig): List<Item> {
        val itens = mutableListOf<Item>()

        // Filmes
        runCatching {
            val cats = categoriasXtream(lista, "get_vod_categories")
            val arr = Rede.baixarJson(apiXtream(lista, "get_vod_streams")) as? JSONArray
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val streamId = o.optString("stream_id")
                    if (streamId.isEmpty()) continue
                    val ext = o.optString("container_extension").ifBlank { "mp4" }
                    itens.add(
                        Item(
                            id = lista.id + "|filme|" + streamId,
                            listaId = lista.id,
                            listaNome = lista.nome,
                            tipo = Tipo.FILME,
                            titulo = o.optString("name"),
                            categoria = cats[o.optString("category_id")] ?: "Filmes",
                            capa = o.optString("stream_icon"),
                            sinopse = o.optString("plot"),
                            elenco = o.optString("cast"),
                            direcao = o.optString("director"),
                            genero = o.optString("genre"),
                            ano = o.optString("releaseDate").take(4),
                            nota = notaReal(o.optString("rating")),
                            url = urlStream(lista, "movie", streamId, ext),
                            adicionadoEm = o.optString("added").toLongOrNull() ?: 0L
                        )
                    )
                }
            }
        }

        // Séries
        runCatching {
            val cats = categoriasXtream(lista, "get_series_categories")
            val arr = Rede.baixarJson(apiXtream(lista, "get_series")) as? JSONArray
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val serieId = o.optString("series_id")
                    if (serieId.isEmpty()) continue
                    val fundos = o.optJSONArray("backdrop_path")
                    itens.add(
                        Item(
                            id = lista.id + "|serie|" + serieId,
                            listaId = lista.id,
                            listaNome = lista.nome,
                            tipo = Tipo.SERIE,
                            titulo = o.optString("name"),
                            categoria = cats[o.optString("category_id")] ?: "Séries",
                            capa = o.optString("cover"),
                            fundo = fundos?.optString(0) ?: "",
                            sinopse = o.optString("plot"),
                            elenco = o.optString("cast"),
                            direcao = o.optString("director"),
                            genero = o.optString("genre"),
                            ano = o.optString("releaseDate").take(4),
                            nota = notaReal(o.optString("rating")),
                            serieId = serieId,
                            adicionadoEm = o.optString("last_modified").toLongOrNull() ?: 0L
                        )
                    )
                }
            }
        }

        // Canais ao vivo
        runCatching {
            val cats = categoriasXtream(lista, "get_live_categories")
            val arr = Rede.baixarJson(apiXtream(lista, "get_live_streams")) as? JSONArray
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val streamId = o.optString("stream_id")
                    if (streamId.isEmpty()) continue
                    itens.add(
                        Item(
                            id = lista.id + "|canal|" + streamId,
                            listaId = lista.id,
                            listaNome = lista.nome,
                            tipo = Tipo.AO_VIVO,
                            titulo = o.optString("name"),
                            categoria = cats[o.optString("category_id")] ?: "Canais",
                            capa = o.optString("stream_icon"),
                            url = urlStream(lista, "live", streamId, "ts"),
                            adicionadoEm = o.optString("added").toLongOrNull() ?: 0L
                        )
                    )
                }
            }
        }

        if (itens.isEmpty()) throw IllegalStateException("Lista vazia ou dados inválidos")
        return itens
    }

    /** Episódios de uma série Xtream, buscados ao abrir os detalhes. */
    fun episodiosXtream(lista: ListaConfig, serieId: String): List<Episodio> {
        val raiz = Rede.baixarJson(
            apiXtream(lista, "get_series_info", "&series_id=${codificar(serieId)}")
        ) as? JSONObject ?: return emptyList()
        val porTemporada = raiz.optJSONObject("episodes") ?: return emptyList()
        val episodios = mutableListOf<Episodio>()
        porTemporada.keys().forEach { chaveTemporada ->
            val arr = porTemporada.optJSONArray(chaveTemporada) ?: return@forEach
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val epId = o.optString("id")
                if (epId.isEmpty()) continue
                val temporada = o.optInt("season", chaveTemporada.toIntOrNull() ?: 1)
                val numero = o.optInt("episode_num", i + 1)
                val ext = o.optString("container_extension").ifBlank { "mp4" }
                val info = o.optJSONObject("info")
                episodios.add(
                    Episodio(
                        id = lista.id + "|ep|" + epId,
                        titulo = "Temporada $temporada · Episódio $numero",
                        temporada = temporada,
                        numero = numero,
                        url = urlStream(lista, "series", epId, ext),
                        capa = info?.optString("movie_image") ?: "",
                        sinopse = info?.optString("plot") ?: ""
                    )
                )
            }
        }
        // Cada episódio uma vez só, em ordem.
        return episodios
            .distinctBy { it.temporada to it.numero }
            .sortedWith(compareBy({ it.temporada }, { it.numero }))
    }
}

// ---------------------------------------------------------------------------
// TMDB opcional (chave do próprio usuário): completa, nunca substitui a lista
// ---------------------------------------------------------------------------

data class ExtraTmdb(
    val capa: String = "",
    val fundo: String = "",
    val sinopse: String = "",
    val nota: Double? = null,
    val ano: String = ""
)

object Tmdb {
    fun buscar(chave: String, item: Item): ExtraTmdb? {
        if (chave.isBlank() || item.tipo == Tipo.AO_VIVO) return null
        val tipoBusca = if (item.tipo == Tipo.SERIE) "tv" else "movie"
        val consulta = codificar(item.tituloLimpo)
        val url = "https://api.themoviedb.org/3/search/$tipoBusca" +
            "?api_key=${codificar(chave)}&language=pt-BR&query=$consulta"
        val raiz = runCatching { Rede.baixarJson(url) as? JSONObject }.getOrNull() ?: return null
        val resultados = raiz.optJSONArray("results") ?: return null
        if (resultados.length() == 0) return null
        val o = resultados.optJSONObject(0) ?: return null
        val capa = o.optString("poster_path")
        val fundo = o.optString("backdrop_path")
        val data = o.optString("release_date").ifBlank { o.optString("first_air_date") }
        return ExtraTmdb(
            capa = if (capa.isNotEmpty()) "https://image.tmdb.org/t/p/w500$capa" else "",
            fundo = if (fundo.isNotEmpty()) "https://image.tmdb.org/t/p/w1280$fundo" else "",
            sinopse = o.optString("overview"),
            nota = o.optDouble("vote_average").takeIf { it > 0.0 },
            ano = data.take(4)
        )
    }
}
