package com.fabio.cloudnine

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AppCloudnine() }
    }
}

private sealed interface Tela {
    data object Inicio : Tela
    data object Home : Tela
    data class Grade(val tipo: Tipo) : Tela
    data object Busca : Tela
    data object MinhaLista : Tela
    data class Detalhes(val itemId: String) : Tela
    data class Player(val reproducao: Reproducao) : Tela
    data object Configuracoes : Tela
    data object Perfil : Tela
    data object AdicionarLista : Tela
}

private const val DOZE_HORAS = 12L * 60 * 60 * 1000

@Composable
fun AppCloudnine() {
    val contexto = LocalContext.current
    val guardado = remember { Guardado(contexto) }
    val escopo = rememberCoroutineScope()

    var temaClaro by remember { mutableStateOf(guardado.temaClaro) }
    val paleta = if (temaClaro) PaletaClara else PaletaEscura
    var perfil by remember { mutableStateOf(guardado.perfilAtual) }
    var listas by remember { mutableStateOf(guardado.listas()) }
    var catalogo by remember { mutableStateOf<List<Item>>(emptyList()) }
    var carregando by remember { mutableStateOf(false) }
    var mensagem by remember { mutableStateOf<String?>(null) }
    var favoritos by remember { mutableStateOf(guardado.favoritos()) }
    var progressos by remember { mutableStateOf(guardado.progressos()) }
    var pilha by remember { mutableStateOf<List<Tela>>(listOf(Tela.Inicio)) }
    val tela = pilha.last()
    var restaurarFocoId by remember { mutableStateOf<String?>(null) }
    val pedidosDeFoco = remember { mutableMapOf<String, FocusRequester>() }
    val estadosFileira = remember { mutableMapOf<String, LazyListState>() }

    fun pedidoFoco(id: String): FocusRequester =
        pedidosDeFoco.getOrPut(id) { FocusRequester() }

    fun irPara(nova: Tela) {
        pilha = pilha + nova
    }

    fun voltar() {
        if (pilha.size > 1) pilha = pilha.dropLast(1)
    }

    fun recarregarCatalogo(mostrarCarregando: Boolean = true) {
        if (listas.isEmpty()) return
        escopo.launch {
            if (mostrarCarregando) carregando = true
            val (itens, erros) = withContext(Dispatchers.IO) {
                Listas.carregarTodas(listas)
            }
            if (itens.isNotEmpty()) {
                catalogo = itens
                withContext(Dispatchers.IO) { guardado.salvarCatalogo(itens) }
            }
            mensagem = erros.firstOrNull()
            carregando = false
        }
    }

    // Abre direto do catálogo salvo; só baixa de novo se estiver velho.
    LaunchedEffect(Unit) {
        if (listas.isEmpty()) {
            pilha = listOf(Tela.AdicionarLista)
            return@LaunchedEffect
        }
        val cache = withContext(Dispatchers.IO) { guardado.lerCatalogo() }
        if (cache != null && cache.first.isNotEmpty()) {
            catalogo = cache.first
            pilha = listOf(Tela.Home)
            if (System.currentTimeMillis() - cache.second > DOZE_HORAS) {
                recarregarCatalogo(mostrarCarregando = false)
            }
        } else {
            pilha = listOf(Tela.Home)
            recarregarCatalogo()
        }
    }

    fun abrirItem(item: Item) {
        restaurarFocoId = item.id
        if (item.tipo == Tipo.AO_VIVO) {
            irPara(Tela.Player(montarReproducao(item, null, catalogo, progressos)))
        } else {
            irPara(Tela.Detalhes(item.id))
        }
    }

    fun tocar(item: Item, episodio: Episodio?, episodios: List<Episodio>) {
        restaurarFocoId = item.id
        val progresso = progressos[item.id]
        val posicao = if (progresso != null &&
            (episodio == null || progresso.episodioId == episodio.id)
        ) progresso.posicaoMs else 0L
        val proximos = if (episodio != null) {
            episodios.dropWhile { it.id != episodio.id }.drop(1)
        } else emptyList()
        irPara(
            Tela.Player(
                Reproducao(
                    item = item,
                    episodio = episodio,
                    url = episodio?.url ?: item.url,
                    titulo = if (episodio != null)
                        "${item.tituloLimpo} — ${episodio.titulo}" else item.tituloLimpo,
                    posicaoInicialMs = posicao,
                    proximos = proximos,
                    servidores = catalogo.filter {
                        it.id != item.id && it.chaveServidor == item.chaveServidor
                    }
                )
            )
        )
    }

    BackHandler(enabled = tela !is Tela.Player && tela !is Tela.Home &&
        !(tela is Tela.AdicionarLista && listas.isEmpty())) {
        voltar()
    }

    MaterialTheme(
        colorScheme = if (temaClaro) lightColorScheme() else darkColorScheme()
    ) {
        Box(Modifier.fillMaxSize().background(paleta.fundo)) {
            when (val atual = tela) {
                is Tela.Inicio -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    CircularProgressIndicator(color = paleta.destaque)
                }

                is Tela.AdicionarLista -> TelaAdicionarLista(
                    paleta = paleta,
                    primeiraVez = listas.isEmpty(),
                    carregando = carregando,
                    mensagem = mensagem,
                    aoAdicionar = { nova ->
                        listas = listas + nova
                        guardado.salvarListas(listas)
                        mensagem = null
                        pilha = listOf(Tela.Home)
                        recarregarCatalogo()
                    },
                    aoVoltar = { voltar() }
                )

                is Tela.Home -> TelaHome(
                    paleta = paleta,
                    catalogo = catalogo,
                    favoritos = favoritos,
                    progressos = progressos,
                    carregando = carregando,
                    mensagem = mensagem,
                    restaurarFocoId = restaurarFocoId,
                    pedidoFoco = ::pedidoFoco,
                    estadoFileira = { nome ->
                        estadosFileira.getOrPut(nome) { LazyListState() }
                    },
                    aoAbrirItem = ::abrirItem,
                    aoNavegar = { destino -> irPara(destino) }
                )

                is Tela.Grade -> TelaGrade(
                    paleta = paleta,
                    tipo = atual.tipo,
                    catalogo = catalogo,
                    favoritos = favoritos,
                    progressos = progressos,
                    restaurarFocoId = restaurarFocoId,
                    pedidoFoco = ::pedidoFoco,
                    aoAbrirItem = ::abrirItem,
                    aoNavegar = { destino -> irPara(destino) }
                )

                is Tela.Busca -> TelaBusca(
                    paleta = paleta,
                    catalogo = catalogo,
                    progressos = progressos,
                    pedidoFoco = ::pedidoFoco,
                    aoAbrirItem = ::abrirItem,
                    aoNavegar = { destino -> irPara(destino) }
                )

                is Tela.MinhaLista -> TelaMinhaLista(
                    paleta = paleta,
                    catalogo = catalogo,
                    favoritos = favoritos,
                    progressos = progressos,
                    pedidoFoco = ::pedidoFoco,
                    aoAbrirItem = ::abrirItem,
                    aoNavegar = { destino -> irPara(destino) }
                )

                is Tela.Detalhes -> {
                    val item = catalogo.firstOrNull { it.id == atual.itemId }
                    if (item == null) {
                        Box(Modifier.fillMaxSize(), Alignment.Center) {
                            TextoTv("Este título não está mais na lista.", 18.sp, paleta.texto)
                        }
                    } else {
                        TelaDetalhes(
                            paleta = paleta,
                            item = item,
                            listas = listas,
                            catalogo = catalogo,
                            favorito = favoritos.contains(item.id),
                            progresso = progressos[item.id],
                            chaveTmdb = guardado.chaveTmdb,
                            aoAlternarFavorito = {
                                guardado.alternarFavorito(item.id)
                                favoritos = guardado.favoritos()
                            },
                            aoTocar = { episodio, episodios ->
                                tocar(item, episodio, episodios)
                            },
                            aoAbrirItem = ::abrirItem,
                            aoVoltar = { voltar() }
                        )
                    }
                }

                is Tela.Player -> TelaPlayer(
                    reproducao = atual.reproducao,
                    aoSalvarProgresso = { progresso ->
                        guardado.salvarProgresso(progresso)
                        progressos = guardado.progressos()
                    },
                    aoTrocarServidor = { servidor ->
                        val anterior = atual.reproducao
                        val posicao = guardado.progressos()[anterior.item.id]
                            ?.posicaoMs ?: anterior.posicaoInicialMs
                        escopo.launch {
                            val episodios = withContext(Dispatchers.IO) {
                                episodiosDoItem(servidor, listas)
                            }
                            val episodio = if (anterior.episodio != null) {
                                episodios.firstOrNull {
                                    it.temporada == anterior.episodio.temporada &&
                                        it.numero == anterior.episodio.numero
                                } ?: episodios.firstOrNull()
                            } else null
                            pilha = pilha.dropLast(1) + Tela.Player(
                                Reproducao(
                                    item = servidor,
                                    episodio = episodio,
                                    url = episodio?.url ?: servidor.url,
                                    titulo = if (episodio != null)
                                        "${servidor.tituloLimpo} — ${episodio.titulo}"
                                    else servidor.tituloLimpo,
                                    posicaoInicialMs = posicao,
                                    proximos = if (episodio != null)
                                        episodios.dropWhile { it.id != episodio.id }.drop(1)
                                    else emptyList(),
                                    servidores = catalogo.filter {
                                        it.id != servidor.id &&
                                            it.chaveServidor == servidor.chaveServidor
                                    }
                                )
                            )
                        }
                    },
                    aoProximoEpisodio = { proximo ->
                        val anterior = atual.reproducao
                        val todos = listOfNotNull(anterior.episodio) + anterior.proximos
                        pilha = pilha.dropLast(1) + Tela.Player(
                            anterior.copy(
                                episodio = proximo,
                                url = proximo.url,
                                titulo = "${anterior.item.tituloLimpo} — ${proximo.titulo}",
                                posicaoInicialMs = 0L,
                                proximos = todos.dropWhile { it.id != proximo.id }.drop(1)
                            )
                        )
                    },
                    aoVoltar = { voltar() }
                )

                is Tela.Configuracoes -> TelaConfiguracoes(
                    paleta = paleta,
                    temaClaro = temaClaro,
                    listas = listas,
                    catalogo = catalogo,
                    perfil = perfil,
                    chaveTmdb = guardado.chaveTmdb,
                    aoTrocarTema = { claro ->
                        temaClaro = claro
                        guardado.temaClaro = claro
                    },
                    aoSalvarTmdb = { guardado.chaveTmdb = it },
                    aoAdicionarLista = { irPara(Tela.AdicionarLista) },
                    aoRemoverLista = { lista ->
                        listas = listas.filter { it.id != lista.id }
                        guardado.salvarListas(listas)
                        if (listas.isEmpty()) {
                            catalogo = emptyList()
                            guardado.apagarCatalogo()
                            pilha = listOf(Tela.AdicionarLista)
                        } else {
                            recarregarCatalogo()
                        }
                    },
                    aoRecarregar = { recarregarCatalogo() },
                    aoNavegar = { destino -> irPara(destino) }
                )

                is Tela.Perfil -> TelaPerfil(
                    paleta = paleta,
                    perfis = guardado.perfis(),
                    perfilAtual = perfil,
                    aoEscolher = { escolhido ->
                        guardado.perfilAtual = escolhido
                        perfil = escolhido
                        favoritos = guardado.favoritos()
                        progressos = guardado.progressos()
                        voltar()
                    },
                    aoCriar = { nome ->
                        guardado.adicionarPerfil(nome)
                        perfil = guardado.perfilAtual
                        favoritos = guardado.favoritos()
                        progressos = guardado.progressos()
                        voltar()
                    },
                    aoNavegar = { destino -> irPara(destino) }
                )
            }

            if (carregando && tela !is Tela.AdicionarLista) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(24.dp)
                        .background(paleta.painel, RoundedCornerShape(12.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        color = paleta.destaque,
                        modifier = Modifier.width(20.dp).height(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    TextoTv("Carregando sua lista…", 14.sp, paleta.texto)
                }
            }
        }
    }
}

private fun montarReproducao(
    item: Item,
    episodio: Episodio?,
    catalogo: List<Item>,
    progressos: Map<String, Progresso>
): Reproducao = Reproducao(
    item = item,
    episodio = episodio,
    url = episodio?.url ?: item.url,
    titulo = item.tituloLimpo,
    posicaoInicialMs = progressos[item.id]?.posicaoMs ?: 0L,
    servidores = catalogo.filter {
        it.id != item.id && it.chaveServidor == item.chaveServidor
    }
)

private fun episodiosDoItem(item: Item, listas: List<ListaConfig>): List<Episodio> {
    if (item.episodios.isNotEmpty()) return item.episodios
    if (item.tipo != Tipo.SERIE || item.serieId.isEmpty()) return emptyList()
    val lista = listas.firstOrNull { it.id == item.listaId } ?: return emptyList()
    if (lista.tipo != "xtream") return emptyList()
    return runCatching { Listas.episodiosXtream(lista, item.serieId) }
        .getOrDefault(emptyList())
}

// ---------------------------------------------------------------------------
// Menu do topo
// ---------------------------------------------------------------------------

@Composable
private fun MenuTopo(paleta: Paleta, aoNavegar: (Tela) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TextoTv("☁ Cloudnine", 24.sp, paleta.texto, FontWeight.Bold)
        Spacer(Modifier.width(18.dp))
        BotaoTv("Ao vivo", paleta) { aoNavegar(Tela.Grade(Tipo.AO_VIVO)) }
        BotaoTv("Filmes", paleta) { aoNavegar(Tela.Grade(Tipo.FILME)) }
        BotaoTv("Séries", paleta) { aoNavegar(Tela.Grade(Tipo.SERIE)) }
        BotaoTv("Buscar", paleta) { aoNavegar(Tela.Busca) }
        BotaoTv("Minha lista", paleta) { aoNavegar(Tela.MinhaLista) }
        Spacer(Modifier.weight(1f))
        BotaoTv("Perfil", paleta) { aoNavegar(Tela.Perfil) }
        BotaoTv("Configurações", paleta) { aoNavegar(Tela.Configuracoes) }
    }
}

// ---------------------------------------------------------------------------
// Home: destaque grande + fileiras
// ---------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TelaHome(
    paleta: Paleta,
    catalogo: List<Item>,
    favoritos: Set<String>,
    progressos: Map<String, Progresso>,
    carregando: Boolean,
    mensagem: String?,
    restaurarFocoId: String?,
    pedidoFoco: (String) -> FocusRequester,
    estadoFileira: (String) -> LazyListState,
    aoAbrirItem: (Item) -> Unit,
    aoNavegar: (Tela) -> Unit
) {
    val filmes = remember(catalogo) { catalogo.filter { it.tipo == Tipo.FILME } }
    val series = remember(catalogo) { catalogo.filter { it.tipo == Tipo.SERIE } }
    val canais = remember(catalogo) { catalogo.filter { it.tipo == Tipo.AO_VIVO } }

    val continuar = remember(catalogo, progressos) {
        progressos.values.sortedByDescending { it.atualizadoEm }
            .mapNotNull { p -> catalogo.firstOrNull { it.id == p.itemId } }
    }
    val recentes = remember(catalogo) {
        (filmes + series).sortedByDescending { it.adicionadoEm }.take(30)
    }
    val melhores = remember(catalogo) {
        (filmes + series).filter { it.nota != null }
            .sortedByDescending { it.nota }.take(30)
    }
    val favoritosItens = remember(catalogo, favoritos) {
        catalogo.filter { favoritos.contains(it.id) }
    }

    val fileiras = remember(continuar, recentes, melhores, favoritosItens, canais) {
        listOf(
            "Continuar assistindo" to continuar,
            "Adicionados recentemente" to recentes,
            "Melhores" to melhores,
            "Favoritos" to favoritosItens,
            "Ao vivo" to canais.take(30)
        ).filter { it.second.isNotEmpty() }
    }

    var candidato by remember(catalogo) {
        mutableStateOf(recentes.firstOrNull() ?: catalogo.firstOrNull())
    }
    var destaque by remember(catalogo) { mutableStateOf(candidato) }
    // O destaque só troca quando a seta para (não a cada card).
    LaunchedEffect(candidato) {
        delay(220)
        destaque = candidato
    }

    val estadoColuna = rememberLazyListState()
    val focoAssistir = remember { FocusRequester() }
    LaunchedEffect(catalogo.isNotEmpty()) {
        if (catalogo.isEmpty()) return@LaunchedEffect
        if (restaurarFocoId != null) {
            val indiceFileira = fileiras.indexOfFirst { (_, itens) ->
                itens.any { it.id == restaurarFocoId }
            }
            if (indiceFileira >= 0) {
                estadoColuna.scrollToItem(indiceFileira + 1)
                val itens = fileiras[indiceFileira].second
                val indiceItem = itens.indexOfFirst { it.id == restaurarFocoId }
                estadoFileira(fileiras[indiceFileira].first)
                    .scrollToItem(indiceItem.coerceAtLeast(0))
                delay(120)
                runCatching { pedidoFoco(restaurarFocoId).requestFocus() }
                return@LaunchedEffect
            }
        }
        runCatching { focoAssistir.requestFocus() }
    }

    RolagemSuave {
        LazyColumn(state = estadoColuna, modifier = Modifier.fillMaxSize()) {
            item {
                MenuTopo(paleta, aoNavegar)
                val item = destaque
                if (item != null) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(300.dp)
                            .padding(horizontal = 32.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(paleta.painel)
                    ) {
                        val imagem = item.fundo.ifEmpty { item.capa }
                        if (imagem.isNotEmpty()) {
                            AsyncImage(
                                model = imagem,
                                contentDescription = item.tituloLimpo,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            paleta.fundo.copy(alpha = 0.95f),
                                            paleta.fundo.copy(alpha = 0.55f),
                                            Color.Transparent
                                        )
                                    )
                                )
                        )
                        Column(
                            Modifier
                                .align(Alignment.CenterStart)
                                .fillMaxWidth(0.55f)
                                .padding(28.dp)
                        ) {
                            SeloAudio(item.audio, paleta)
                            Spacer(Modifier.height(8.dp))
                            TextoTv(item.tituloLimpo, 34.sp, paleta.texto, FontWeight.Bold, maxLinhas = 2)
                            val meta = listOfNotNull(
                                item.nota?.let { "★ %.1f".format(it) },
                                item.ano.takeIf { it.isNotEmpty() },
                                item.genero.takeIf { it.isNotEmpty() },
                                item.tipo.rotulo
                            ).joinToString("  ·  ")
                            if (meta.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                TextoTv(meta, 14.sp, paleta.textoSuave, maxLinhas = 1)
                            }
                            if (item.sinopse.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                TextoTv(item.sinopse, 14.sp, paleta.texto, maxLinhas = 3)
                            }
                            Spacer(Modifier.height(14.dp))
                            BotaoTv("▶  Assistir", paleta, foco = focoAssistir) {
                                aoAbrirItem(item)
                            }
                        }
                    }
                } else if (!carregando) {
                    Column(Modifier.padding(32.dp)) {
                        TextoTv("Sua lista ainda não carregou.", 22.sp, paleta.texto, FontWeight.Bold)
                        mensagem?.let {
                            Spacer(Modifier.height(8.dp))
                            TextoTv(it, 16.sp, paleta.textoSuave)
                        }
                    }
                }
                if (catalogo.isNotEmpty()) {
                    TextoTv(
                        "${filmes.size} filmes  ·  ${series.size} séries  ·  ${canais.size} canais",
                        13.sp, paleta.textoSuave,
                        modifier = Modifier.padding(start = 32.dp, top = 12.dp)
                    )
                }
            }

            items(fileiras, key = { it.first }) { (nome, itens) ->
                TituloSecao(nome, paleta)
                LazyRow(
                    state = estadoFileira(nome),
                    modifier = Modifier.focusGroup().focusRestorer(),
                    contentPadding = PaddingValues(horizontal = 32.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(itens, key = { it.id }) { item ->
                        CardPoster(
                            item = item,
                            paleta = paleta,
                            progresso = progressos[item.id],
                            foco = pedidoFoco(item.id),
                            aoFocar = { candidato = item }
                        ) { aoAbrirItem(item) }
                    }
                }
            }

            item { Spacer(Modifier.height(36.dp)) }
        }
    }
}

// ---------------------------------------------------------------------------
// Grade por tipo, com categorias da lista
// ---------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TelaGrade(
    paleta: Paleta,
    tipo: Tipo,
    catalogo: List<Item>,
    favoritos: Set<String>,
    progressos: Map<String, Progresso>,
    restaurarFocoId: String?,
    pedidoFoco: (String) -> FocusRequester,
    aoAbrirItem: (Item) -> Unit,
    aoNavegar: (Tela) -> Unit
) {
    val doTipo = remember(catalogo, tipo) { catalogo.filter { it.tipo == tipo } }
    val categoriasLista = remember(doTipo) {
        doTipo.map { it.categoria }.distinct().sorted()
    }
    val categorias = remember(categoriasLista) {
        listOf("Todas", "Continuar assistindo", "Favoritos", "Adicionados recentemente") +
            categoriasLista
    }
    var categoria by remember(tipo) { mutableStateOf("Todas") }
    val itens = remember(doTipo, categoria, favoritos, progressos) {
        when (categoria) {
            "Todas" -> doTipo
            "Continuar assistindo" -> progressos.values
                .sortedByDescending { it.atualizadoEm }
                .mapNotNull { p -> doTipo.firstOrNull { it.id == p.itemId } }
            "Favoritos" -> doTipo.filter { favoritos.contains(it.id) }
            "Adicionados recentemente" ->
                doTipo.sortedByDescending { it.adicionadoEm }.take(200)
            else -> doTipo.filter { it.categoria == categoria }
        }
    }
    val estadoGrade = rememberLazyGridState()
    LaunchedEffect(itens.isNotEmpty()) {
        if (restaurarFocoId == null || itens.isEmpty()) return@LaunchedEffect
        val indice = itens.indexOfFirst { it.id == restaurarFocoId }
        if (indice >= 0) {
            estadoGrade.scrollToItem(indice)
            delay(120)
            runCatching { pedidoFoco(restaurarFocoId).requestFocus() }
        }
    }

    Column(Modifier.fillMaxSize()) {
        MenuTopo(paleta, aoNavegar)
        Row(
            Modifier.padding(horizontal = 32.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextoTv(tipo.rotulo, 26.sp, paleta.texto, FontWeight.Bold)
            Spacer(Modifier.width(14.dp))
            TextoTv("${itens.size} títulos", 14.sp, paleta.textoSuave)
        }
        LazyRow(
            modifier = Modifier.focusGroup().focusRestorer(),
            contentPadding = PaddingValues(horizontal = 32.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(categorias, key = { it }) { nome ->
                BotaoTv(nome, paleta, selecionado = nome == categoria) {
                    categoria = nome
                }
            }
        }
        if (itens.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                TextoTv("Nada aqui ainda.", 18.sp, paleta.textoSuave)
            }
        } else {
            RolagemSuave {
                LazyVerticalGrid(
                    state = estadoGrade,
                    columns = GridCells.Fixed(6),
                    modifier = Modifier.fillMaxSize().focusGroup().focusRestorer(),
                    contentPadding = PaddingValues(horizontal = 32.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    items(itens, key = { it.id }) { item ->
                        CardPoster(
                            item = item,
                            paleta = paleta,
                            progresso = progressos[item.id],
                            foco = pedidoFoco(item.id)
                        ) { aoAbrirItem(item) }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Busca
// ---------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TelaBusca(
    paleta: Paleta,
    catalogo: List<Item>,
    progressos: Map<String, Progresso>,
    pedidoFoco: (String) -> FocusRequester,
    aoAbrirItem: (Item) -> Unit,
    aoNavegar: (Tela) -> Unit
) {
    var termo by remember { mutableStateOf("") }
    val resultados = remember(catalogo, termo) {
        val busca = normalizar(termo)
        if (busca.length < 2) emptyList()
        else catalogo.filter { normalizar(it.titulo).contains(busca) }.take(300)
    }
    Column(Modifier.fillMaxSize()) {
        MenuTopo(paleta, aoNavegar)
        Column(Modifier.padding(horizontal = 32.dp)) {
            TextoTv("Buscar", 26.sp, paleta.texto, FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            CampoTexto(
                valor = termo,
                aoMudar = { termo = it },
                rotulo = "Nome do filme, série ou canal",
                paleta = paleta,
                modifier = Modifier.fillMaxWidth(0.6f)
            )
            Spacer(Modifier.height(8.dp))
            TextoTv(
                when {
                    termo.length < 2 -> "Digite pelo menos 2 letras."
                    resultados.isEmpty() -> "Nada encontrado para “$termo”."
                    else -> "${resultados.size} resultado(s)"
                },
                14.sp, paleta.textoSuave
            )
        }
        RolagemSuave {
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                modifier = Modifier.fillMaxSize().focusGroup().focusRestorer(),
                contentPadding = PaddingValues(horizontal = 32.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                items(resultados, key = { it.id }) { item ->
                    CardPoster(
                        item = item,
                        paleta = paleta,
                        progresso = progressos[item.id],
                        foco = pedidoFoco(item.id)
                    ) { aoAbrirItem(item) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Minha lista (favoritos)
// ---------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TelaMinhaLista(
    paleta: Paleta,
    catalogo: List<Item>,
    favoritos: Set<String>,
    progressos: Map<String, Progresso>,
    pedidoFoco: (String) -> FocusRequester,
    aoAbrirItem: (Item) -> Unit,
    aoNavegar: (Tela) -> Unit
) {
    val itens = remember(catalogo, favoritos) {
        catalogo.filter { favoritos.contains(it.id) }
    }
    Column(Modifier.fillMaxSize()) {
        MenuTopo(paleta, aoNavegar)
        TextoTv(
            "Minha lista", 26.sp, paleta.texto, FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
        if (itens.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                TextoTv(
                    "Nada favoritado ainda. Abra um título e toque em Favoritar.",
                    17.sp, paleta.textoSuave
                )
            }
        } else {
            RolagemSuave {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(6),
                    modifier = Modifier.fillMaxSize().focusGroup().focusRestorer(),
                    contentPadding = PaddingValues(horizontal = 32.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    items(itens, key = { it.id }) { item ->
                        CardPoster(
                            item = item,
                            paleta = paleta,
                            progresso = progressos[item.id],
                            foco = pedidoFoco(item.id)
                        ) { aoAbrirItem(item) }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Detalhes
// ---------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TelaDetalhes(
    paleta: Paleta,
    item: Item,
    listas: List<ListaConfig>,
    catalogo: List<Item>,
    favorito: Boolean,
    progresso: Progresso?,
    chaveTmdb: String,
    aoAlternarFavorito: () -> Unit,
    aoTocar: (Episodio?, List<Episodio>) -> Unit,
    aoAbrirItem: (Item) -> Unit,
    aoVoltar: () -> Unit
) {
    var episodios by remember(item.id) { mutableStateOf(item.episodios) }
    var carregandoEpisodios by remember(item.id) {
        mutableStateOf(item.tipo == Tipo.SERIE && item.episodios.isEmpty())
    }
    var extra by remember(item.id) { mutableStateOf<ExtraTmdb?>(null) }
    var temporada by remember(item.id) { mutableStateOf<Int?>(null) }

    LaunchedEffect(item.id) {
        if (item.tipo == Tipo.SERIE && episodios.isEmpty()) {
            episodios = withContext(Dispatchers.IO) { episodiosDoItem(item, listas) }
            carregandoEpisodios = false
        }
        if (chaveTmdb.isNotBlank()) {
            extra = withContext(Dispatchers.IO) {
                runCatching { Tmdb.buscar(chaveTmdb, item) }.getOrNull()
            }
        }
    }

    // Capas da lista E do TMDB juntos: a lista manda, o TMDB completa.
    val capa = item.capa.ifEmpty { extra?.capa ?: "" }
    val fundo = item.fundo.ifEmpty { extra?.fundo ?: "" }.ifEmpty { capa }
    val sinopse = item.sinopse.ifEmpty { extra?.sinopse ?: "" }
    val nota = item.nota ?: extra?.nota
    val ano = item.ano.ifEmpty { extra?.ano ?: "" }

    val temporadas = remember(episodios) { episodios.map { it.temporada }.distinct().sorted() }
    val temporadaAtual = temporada ?: progresso?.temporada?.takeIf { it > 0 }
        ?: temporadas.firstOrNull()
    val episodiosDaTemporada = episodios.filter { it.temporada == temporadaAtual }
    val episodioContinuar = episodios.firstOrNull { it.id == progresso?.episodioId }
        ?: episodios.firstOrNull()

    val relacionados = remember(catalogo, item) {
        catalogo.filter {
            it.id != item.id && it.tipo == item.tipo &&
                (it.categoria == item.categoria ||
                    (item.genero.isNotEmpty() && it.genero == item.genero))
        }.take(20)
    }

    val focoAssistir = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(100)
        runCatching { focoAssistir.requestFocus() }
    }

    RolagemSuave {
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Box(Modifier.fillMaxWidth().height(340.dp)) {
                    if (fundo.isNotEmpty()) {
                        AsyncImage(
                            model = fundo,
                            contentDescription = item.tituloLimpo,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, paleta.fundo)
                            )
                        )
                    )
                    Row(
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 32.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        if (capa.isNotEmpty()) {
                            AsyncImage(
                                model = capa,
                                contentDescription = item.tituloLimpo,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(132.dp).height(198.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Spacer(Modifier.width(22.dp))
                        }
                        Column(Modifier.fillMaxWidth(0.72f)) {
                            SeloAudio(item.audio, paleta)
                            Spacer(Modifier.height(6.dp))
                            TextoTv(item.tituloLimpo, 36.sp, paleta.texto, FontWeight.Bold, maxLinhas = 2)
                            val meta = listOfNotNull(
                                nota?.let { "★ %.1f".format(it) },
                                ano.takeIf { it.isNotEmpty() },
                                item.genero.takeIf { it.isNotEmpty() },
                                item.categoria,
                                item.listaNome
                            ).joinToString("  ·  ")
                            Spacer(Modifier.height(6.dp))
                            TextoTv(meta, 14.sp, paleta.textoSuave, maxLinhas = 1)
                            if (sinopse.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                TextoTv(sinopse, 15.sp, paleta.texto, maxLinhas = 4)
                            }
                            if (item.elenco.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                TextoTv("Elenco: ${item.elenco}", 13.sp, paleta.textoSuave, maxLinhas = 2)
                            }
                            if (item.direcao.isNotEmpty()) {
                                TextoTv("Direção: ${item.direcao}", 13.sp, paleta.textoSuave, maxLinhas = 1)
                            }
                        }
                    }
                }
                Row(
                    Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BotaoTv(
                        texto = when {
                            item.tipo == Tipo.SERIE && carregandoEpisodios -> "Carregando episódios…"
                            progresso != null && progresso.posicaoMs > 5_000 ->
                                if (episodioContinuar != null)
                                    "▶  Continuar T${episodioContinuar.temporada} · E${episodioContinuar.numero}"
                                else "▶  Continuar"
                            else -> "▶  Assistir"
                        },
                        paleta = paleta,
                        foco = focoAssistir
                    ) {
                        if (item.tipo == Tipo.SERIE) {
                            episodioContinuar?.let { aoTocar(it, episodios) }
                        } else {
                            aoTocar(null, emptyList())
                        }
                    }
                    BotaoTv(
                        if (favorito) "♥  Na Minha lista" else "♡  Favoritar",
                        paleta
                    ) { aoAlternarFavorito() }
                    BotaoTv("Voltar", paleta) { aoVoltar() }
                }
            }

            if (item.tipo == Tipo.SERIE) {
                item {
                    TituloSecao("Episódios", paleta)
                    if (carregandoEpisodios) {
                        Row(
                            Modifier.padding(horizontal = 32.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                color = paleta.destaque,
                                modifier = Modifier.width(20.dp).height(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            TextoTv("Buscando os episódios na lista…", 15.sp, paleta.textoSuave)
                        }
                    } else if (episodios.isEmpty()) {
                        TextoTv(
                            "Nenhum episódio encontrado nesta série.",
                            15.sp, paleta.textoSuave,
                            modifier = Modifier.padding(horizontal = 32.dp)
                        )
                    }
                    if (temporadas.size > 1) {
                        LazyRow(
                            modifier = Modifier.focusGroup().focusRestorer(),
                            contentPadding = PaddingValues(horizontal = 32.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(temporadas, key = { it }) { numeroTemporada ->
                                BotaoTv(
                                    "Temporada $numeroTemporada", paleta,
                                    selecionado = numeroTemporada == temporadaAtual
                                ) { temporada = numeroTemporada }
                            }
                        }
                    }
                }
                items(episodiosDaTemporada, key = { it.id }) { episodio ->
                    CaixaFocavel(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 32.dp, vertical = 4.dp),
                        aoClicar = { aoTocar(episodio, episodios) }
                    ) { focado ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(
                                    if (focado) paleta.destaque else paleta.painel,
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 18.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextoTv(
                                "▶  ${episodio.titulo}", 16.sp,
                                if (focado) paleta.sobreDestaque else paleta.texto,
                                FontWeight.Bold
                            )
                            if (progresso?.episodioId == episodio.id &&
                                progresso.posicaoMs > 5_000
                            ) {
                                Spacer(Modifier.width(12.dp))
                                TextoTv(
                                    "continuar de onde parou", 13.sp,
                                    if (focado) paleta.sobreDestaque else paleta.destaque
                                )
                            }
                        }
                    }
                }
            }

            if (relacionados.isNotEmpty()) {
                item { TituloSecao("Relacionados", paleta) }
                item {
                    LazyRow(
                        modifier = Modifier.focusGroup().focusRestorer(),
                        contentPadding = PaddingValues(horizontal = 32.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(relacionados, key = { it.id }) { relacionado ->
                            CardPoster(item = relacionado, paleta = paleta) {
                                aoAbrirItem(relacionado)
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(36.dp)) }
        }
    }
}

// ---------------------------------------------------------------------------
// Campo de texto (abre o teclado do aparelho: dá pra colar do celular)
// ---------------------------------------------------------------------------

@Composable
private fun CampoTexto(
    valor: String,
    aoMudar: (String) -> Unit,
    rotulo: String,
    paleta: Paleta,
    modifier: Modifier = Modifier,
    senha: Boolean = false
) {
    OutlinedTextField(
        value = valor,
        onValueChange = aoMudar,
        label = {
            TextoTv(rotulo, 14.sp, paleta.textoSuave)
        },
        singleLine = true,
        visualTransformation = if (senha) PasswordVisualTransformation()
        else androidx.compose.ui.text.input.VisualTransformation.None,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = paleta.texto,
            unfocusedTextColor = paleta.texto,
            focusedBorderColor = paleta.destaque,
            unfocusedBorderColor = paleta.textoSuave,
            focusedContainerColor = paleta.painel,
            unfocusedContainerColor = paleta.painel,
            cursorColor = paleta.destaque
        ),
        modifier = modifier
    )
}

// ---------------------------------------------------------------------------
// Primeira entrada / adicionar lista
// ---------------------------------------------------------------------------

@Composable
private fun TelaAdicionarLista(
    paleta: Paleta,
    primeiraVez: Boolean,
    carregando: Boolean,
    mensagem: String?,
    aoAdicionar: (ListaConfig) -> Unit,
    aoVoltar: () -> Unit
) {
    var tipo by remember { mutableStateOf("xtream") }
    var nome by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var servidor by remember { mutableStateOf("") }
    var usuario by remember { mutableStateOf("") }
    var senha by remember { mutableStateOf("") }
    var aviso by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 64.dp, vertical = 36.dp)
    ) {
        TextoTv("☁ Cloudnine", 36.sp, paleta.texto, FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        TextoTv(
            if (primeiraVez) "Vamos adicionar a sua lista para começar."
            else "Adicionar outra lista. As listas aparecem juntas no catálogo.",
            17.sp, paleta.textoSuave
        )
        Spacer(Modifier.height(10.dp))
        TextoTv(
            "Toque num campo para abrir o teclado do aparelho — dá pra colar a lista do celular.",
            14.sp, paleta.textoSuave
        )
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BotaoTv("Xtream (servidor, usuário e senha)", paleta, selecionado = tipo == "xtream") {
                tipo = "xtream"
            }
            BotaoTv("M3U (endereço da lista)", paleta, selecionado = tipo == "m3u") {
                tipo = "m3u"
            }
        }
        Spacer(Modifier.height(18.dp))
        CampoTexto(
            nome, { nome = it }, "Nome da lista (ex.: Minha lista)",
            paleta, Modifier.fillMaxWidth(0.55f)
        )
        Spacer(Modifier.height(14.dp))
        if (tipo == "m3u") {
            CampoTexto(
                url, { url = it }, "Endereço M3U da lista",
                paleta, Modifier.fillMaxWidth(0.8f)
            )
        } else {
            CampoTexto(
                servidor, { servidor = it }, "Servidor (ex.: http://servidor.com:8080)",
                paleta, Modifier.fillMaxWidth(0.8f)
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                CampoTexto(
                    usuario, { usuario = it }, "Usuário",
                    paleta, Modifier.width(320.dp)
                )
                CampoTexto(
                    senha, { senha = it }, "Senha",
                    paleta, Modifier.width(320.dp), senha = true
                )
            }
        }
        (aviso ?: mensagem)?.let {
            Spacer(Modifier.height(14.dp))
            TextoTv(it, 15.sp, Color(0xFFFCA5A5))
        }
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BotaoTv(
                if (carregando) "Carregando…" else "Adicionar e entrar", paleta
            ) {
                val nomeFinal = nome.trim().ifEmpty { "Minha lista" }
                when {
                    tipo == "m3u" && url.trim().isEmpty() ->
                        aviso = "Cole o endereço M3U da lista."
                    tipo == "xtream" && (servidor.trim().isEmpty() ||
                        usuario.trim().isEmpty() || senha.isEmpty()) ->
                        aviso = "Preencha servidor, usuário e senha."
                    else -> {
                        aviso = null
                        aoAdicionar(
                            ListaConfig(
                                id = UUID.randomUUID().toString(),
                                nome = nomeFinal,
                                tipo = tipo,
                                url = url.trim(),
                                servidor = servidor.trim(),
                                usuario = usuario.trim(),
                                senha = senha
                            )
                        )
                    }
                }
            }
            if (!primeiraVez) {
                BotaoTv("Voltar", paleta) { aoVoltar() }
            }
        }
        Spacer(Modifier.height(16.dp))
        TextoTv(
            "Sua lista fica guardada só neste aparelho e nunca aparece na tela depois.",
            13.sp, paleta.textoSuave
        )
    }
}

// ---------------------------------------------------------------------------
// Configurações
// ---------------------------------------------------------------------------

@Composable
private fun TelaConfiguracoes(
    paleta: Paleta,
    temaClaro: Boolean,
    listas: List<ListaConfig>,
    catalogo: List<Item>,
    perfil: String,
    chaveTmdb: String,
    aoTrocarTema: (Boolean) -> Unit,
    aoSalvarTmdb: (String) -> Unit,
    aoAdicionarLista: () -> Unit,
    aoRemoverLista: (ListaConfig) -> Unit,
    aoRecarregar: () -> Unit,
    aoNavegar: (Tela) -> Unit
) {
    var chave by remember(chaveTmdb) { mutableStateOf(chaveTmdb) }
    var salvo by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        MenuTopo(paleta, aoNavegar)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 32.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                TextoTv("Configurações", 26.sp, paleta.texto, FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                TextoTv(
                    "Perfil: $perfil  ·  ${catalogo.count { it.tipo == Tipo.FILME }} filmes  ·  " +
                        "${catalogo.count { it.tipo == Tipo.SERIE }} séries  ·  " +
                        "${catalogo.count { it.tipo == Tipo.AO_VIVO }} canais",
                    14.sp, paleta.textoSuave
                )
            }
            item {
                TituloSecao("Aparência", paleta)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BotaoTv("Tema escuro", paleta, selecionado = !temaClaro) {
                        aoTrocarTema(false)
                    }
                    BotaoTv("Tema claro", paleta, selecionado = temaClaro) {
                        aoTrocarTema(true)
                    }
                }
            }
            item {
                TituloSecao("Minhas listas", paleta)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    listas.forEach { lista ->
                        val quantidade = catalogo.count { it.listaId == lista.id }
                        Row(
                            Modifier
                                .fillMaxWidth(0.85f)
                                .background(paleta.painel, RoundedCornerShape(12.dp))
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                TextoTv(lista.nome, 17.sp, paleta.texto, FontWeight.Bold)
                                TextoTv(
                                    "${if (lista.tipo == "xtream") "Xtream" else "M3U"}  ·  $quantidade títulos",
                                    13.sp, paleta.textoSuave
                                )
                            }
                            BotaoTv("Remover", paleta) { aoRemoverLista(lista) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        BotaoTv("Adicionar lista", paleta) { aoAdicionarLista() }
                        BotaoTv("Carregar lista completa agora", paleta) { aoRecarregar() }
                    }
                }
            }
            item {
                TituloSecao("Capas e informações (TMDB)", paleta)
                TextoTv(
                    "Opcional: com a sua chave do TMDB, o Cloudnine completa capa, fundo, " +
                        "sinopse e nota que a lista não traz. A capa da lista continua mandando.",
                    14.sp, paleta.textoSuave
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CampoTexto(
                        chave, { chave = it; salvo = false },
                        "Chave do TMDB", paleta, Modifier.width(460.dp)
                    )
                    BotaoTv("Salvar", paleta) {
                        aoSalvarTmdb(chave)
                        salvo = true
                    }
                    if (salvo) TextoTv("Salvo ✓", 15.sp, paleta.destaque, FontWeight.Bold)
                }
            }
            item { Spacer(Modifier.height(30.dp)) }
        }
    }
}

// ---------------------------------------------------------------------------
// Perfil
// ---------------------------------------------------------------------------

@Composable
private fun TelaPerfil(
    paleta: Paleta,
    perfis: List<String>,
    perfilAtual: String,
    aoEscolher: (String) -> Unit,
    aoCriar: (String) -> Unit,
    aoNavegar: (Tela) -> Unit
) {
    var novoNome by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        MenuTopo(paleta, aoNavegar)
        Column(Modifier.padding(horizontal = 32.dp)) {
            TextoTv("Quem está assistindo?", 26.sp, paleta.texto, FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            TextoTv(
                "Cada perfil tem seu Continuar assistindo e sua Minha lista.",
                14.sp, paleta.textoSuave
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                perfis.forEach { nome ->
                    BotaoTv(
                        if (nome == perfilAtual) "● $nome" else nome,
                        paleta,
                        selecionado = nome == perfilAtual
                    ) { aoEscolher(nome) }
                }
            }
            Spacer(Modifier.height(28.dp))
            TextoTv("Novo perfil", 18.sp, paleta.texto, FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CampoTexto(
                    novoNome, { novoNome = it }, "Nome do perfil",
                    paleta, Modifier.width(360.dp)
                )
                BotaoTv("Criar perfil", paleta) {
                    if (novoNome.trim().isNotEmpty()) aoCriar(novoNome.trim())
                }
            }
        }
    }
}
