package com.fabio.cloudnine

import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

data class Reproducao(
    val item: Item,
    val episodio: Episodio? = null,
    val url: String,
    val titulo: String,
    val posicaoInicialMs: Long = 0L,
    val proximos: List<Episodio> = emptyList(),
    val servidores: List<Item> = emptyList()
)

private fun formatarTempo(ms: Long): String {
    if (ms <= 0) return "0:00"
    val totalSeg = ms / 1000
    val h = totalSeg / 3600
    val m = (totalSeg % 3600) / 60
    val s = totalSeg % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@Composable
fun TelaPlayer(
    reproducao: Reproducao,
    aoSalvarProgresso: (Progresso) -> Unit,
    aoTrocarServidor: (Item) -> Unit,
    aoProximoEpisodio: (Episodio) -> Unit,
    aoVoltar: () -> Unit
) {
    val contexto = LocalContext.current
    var atual by remember(reproducao) { mutableStateOf(reproducao) }
    var tocando by remember { mutableStateOf(true) }
    var posicao by remember { mutableLongStateOf(0L) }
    var duracao by remember { mutableLongStateOf(0L) }
    var controlesVisiveis by remember { mutableStateOf(true) }
    var erro by remember { mutableStateOf<String?>(null) }
    var menuFaixas by remember { mutableStateOf<String?>(null) } // "audio" ou "legenda"
    var faixas by remember { mutableStateOf<Tracks?>(null) }
    var ultimaInteracao by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val focoPausar = remember { FocusRequester() }

    val player = remember {
        ExoPlayer.Builder(contexto).build().apply {
            playWhenReady = true
        }
    }

    fun salvar() {
        if (atual.item.tipo == Tipo.AO_VIVO) return
        aoSalvarProgresso(
            Progresso(
                itemId = atual.item.id,
                episodioId = atual.episodio?.id ?: "",
                temporada = atual.episodio?.temporada ?: 0,
                numero = atual.episodio?.numero ?: 0,
                posicaoMs = player.currentPosition.coerceAtLeast(0L),
                duracaoMs = player.duration.coerceAtLeast(0L),
                atualizadoEm = System.currentTimeMillis()
            )
        )
    }

    // Tela acesa enquanto assiste.
    DisposableEffect(Unit) {
        val atividade = contexto as? ComponentActivity
        atividade?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            atividade?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    DisposableEffect(player) {
        val ouvinte = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                tocando = isPlaying
            }

            override fun onPlayerError(error: PlaybackException) {
                erro = "Não consegui tocar este conteúdo."
                controlesVisiveis = true
            }

            override fun onTracksChanged(tracks: Tracks) {
                faixas = tracks
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    salvar()
                    val proximo = atual.proximos.firstOrNull()
                    if (proximo != null) aoProximoEpisodio(proximo)
                }
            }
        }
        player.addListener(ouvinte)
        onDispose {
            salvar()
            player.removeListener(ouvinte)
            player.release()
        }
    }

    LaunchedEffect(atual.url) {
        erro = null
        player.setMediaItem(MediaItem.fromUri(atual.url))
        player.prepare()
        if (atual.posicaoInicialMs > 5_000 && atual.item.tipo != Tipo.AO_VIVO) {
            player.seekTo(atual.posicaoInicialMs)
        }
        player.play()
        controlesVisiveis = true
        ultimaInteracao = System.currentTimeMillis()
    }

    // Relógio da barra de progresso + salvar de tempos em tempos.
    LaunchedEffect(Unit) {
        var contador = 0
        while (true) {
            delay(500)
            posicao = player.currentPosition.coerceAtLeast(0L)
            duracao = player.duration.coerceAtLeast(0L)
            contador++
            if (contador % 20 == 0 && tocando) salvar()
            if (controlesVisiveis && menuFaixas == null && erro == null &&
                System.currentTimeMillis() - ultimaInteracao > 5_000
            ) {
                controlesVisiveis = false
            }
        }
    }

    LaunchedEffect(controlesVisiveis, menuFaixas, erro) {
        if (controlesVisiveis && menuFaixas == null) {
            runCatching { focoPausar.requestFocus() }
        }
    }

    fun interagiu() {
        controlesVisiveis = true
        ultimaInteracao = System.currentTimeMillis()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { evento ->
                if (evento.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (evento.key.nativeKeyCode) {
                    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                        if (menuFaixas != null) {
                            menuFaixas = null
                        } else {
                            salvar()
                            aoVoltar()
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (!controlesVisiveis) {
                            player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0L))
                            interagiu()
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (!controlesVisiveis) {
                            player.seekTo(player.currentPosition + 10_000)
                            interagiu()
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (!controlesVisiveis) {
                            if (player.isPlaying) player.pause() else player.play()
                            interagiu()
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                    KeyEvent.KEYCODE_MENU -> {
                        if (!controlesVisiveis) {
                            interagiu()
                            true
                        } else false
                    }
                    else -> false
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = false
                    setKeepContentOnPlayerReset(true)
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (controlesVisiveis || erro != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0xCC050B16))
                    .padding(horizontal = 32.dp, vertical = 18.dp)
            ) {
                TextoTv(atual.titulo, 20.sp, Color.White, FontWeight.Bold)
                if (atual.item.audio != null) {
                    TextoTv(atual.item.audio!!, 13.sp, Color(0xFF7DD3FC))
                }
                erro?.let {
                    Spacer(Modifier.height(6.dp))
                    TextoTv(it, 15.sp, Color(0xFFFCA5A5))
                }
                if (atual.item.tipo != Tipo.AO_VIVO && duracao > 0) {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .background(Color(0xFF334155), RoundedCornerShape(3.dp))
                    ) {
                        val fracao = (posicao.toFloat() / duracao).coerceIn(0f, 1f)
                        Box(
                            Modifier
                                .fillMaxWidth(fracao)
                                .height(5.dp)
                                .background(Color(0xFF38BDF8), RoundedCornerShape(3.dp))
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    TextoTv(
                        "${formatarTempo(posicao)}  /  ${formatarTempo(duracao)}",
                        13.sp, Color(0xFFCBD5E1)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BotaoPlayer(
                        texto = if (tocando) "❚❚  Pausar" else "▶  Assistir",
                        foco = focoPausar
                    ) {
                        interagiu()
                        if (player.isPlaying) player.pause() else player.play()
                    }
                    if (atual.item.tipo != Tipo.AO_VIVO) {
                        BotaoPlayer("↺ 10s") {
                            interagiu()
                            player.seekTo((player.currentPosition - 10_000).coerceAtLeast(0L))
                        }
                        BotaoPlayer("10s ↻") {
                            interagiu()
                            player.seekTo(player.currentPosition + 10_000)
                        }
                        if (atual.posicaoInicialMs > 5_000 || posicao > 30_000) {
                            BotaoPlayer("Começar do início") {
                                interagiu()
                                player.seekTo(0L)
                                player.play()
                            }
                        }
                    }
                    if (atual.proximos.isNotEmpty()) {
                        BotaoPlayer("Próximo episódio ▶") {
                            salvar()
                            aoProximoEpisodio(atual.proximos.first())
                        }
                    }
                    BotaoPlayer("Áudio") {
                        interagiu()
                        menuFaixas = if (menuFaixas == "audio") null else "audio"
                    }
                    BotaoPlayer("Legendas") {
                        interagiu()
                        menuFaixas = if (menuFaixas == "legenda") null else "legenda"
                    }
                    if (atual.servidores.isNotEmpty()) {
                        BotaoPlayer("Servidor") {
                            salvar()
                            aoTrocarServidor(atual.servidores.first())
                        }
                    }
                    BotaoPlayer("Voltar") {
                        salvar()
                        aoVoltar()
                    }
                }

                if (erro != null && atual.servidores.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    BotaoPlayer("Trocar de servidor") {
                        salvar()
                        aoTrocarServidor(atual.servidores.first())
                    }
                }

                menuFaixas?.let { qual ->
                    Spacer(Modifier.height(12.dp))
                    MenuFaixas(
                        faixas = faixas,
                        tipo = if (qual == "audio") C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT,
                        titulo = if (qual == "audio") "Áudio" else "Legendas",
                        aoEscolher = { grupo, indice ->
                            val parametros = player.trackSelectionParameters.buildUpon()
                            if (grupo == null) {
                                parametros.setTrackTypeDisabled(
                                    if (qual == "audio") C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT,
                                    true
                                )
                            } else {
                                parametros
                                    .setTrackTypeDisabled(
                                        if (qual == "audio") C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT,
                                        false
                                    )
                                    .setOverrideForType(
                                        TrackSelectionOverride(grupo.mediaTrackGroup, indice)
                                    )
                            }
                            player.trackSelectionParameters = parametros.build()
                            menuFaixas = null
                            interagiu()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MenuFaixas(
    faixas: Tracks?,
    tipo: Int,
    titulo: String,
    aoEscolher: (Tracks.Group?, Int) -> Unit
) {
    Column {
        TextoTv(titulo, 15.sp, Color.White, FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tipo == C.TRACK_TYPE_TEXT) {
                BotaoPlayer("Desligada") { aoEscolher(null, 0) }
            }
            val grupos = faixas?.groups?.filter { it.type == tipo } ?: emptyList()
            var alguma = false
            grupos.forEach { grupo ->
                for (i in 0 until grupo.length) {
                    if (!grupo.isTrackSupported(i)) continue
                    alguma = true
                    val formato = grupo.getTrackFormat(i)
                    val nome = formato.label
                        ?: formato.language?.uppercase()
                        ?: "Faixa ${i + 1}"
                    val selecionada = grupo.isTrackSelected(i)
                    BotaoPlayer(if (selecionada) "● $nome" else nome) {
                        aoEscolher(grupo, i)
                    }
                }
            }
            if (!alguma) {
                TextoTv(
                    if (tipo == C.TRACK_TYPE_AUDIO) "Nenhum áudio extra neste conteúdo."
                    else "Nenhuma legenda neste conteúdo.",
                    14.sp, Color(0xFFCBD5E1)
                )
            }
        }
    }
}

@Composable
fun BotaoPlayer(
    texto: String,
    foco: FocusRequester? = null,
    aoClicar: () -> Unit
) {
    var focado by remember { mutableStateOf(false) }
    val interacao = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .then(if (foco != null) Modifier.focusRequester(foco) else Modifier)
            .onFocusChanged { focado = it.isFocused }
            .background(
                if (focado) Color(0xFF38BDF8) else Color(0xFF1E293B),
                RoundedCornerShape(10.dp)
            )
            .border(
                width = if (focado) 2.dp else 1.dp,
                color = if (focado) Color.White else Color(0xFF475569),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(interactionSource = interacao, indication = null) { aoClicar() }
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        TextoTv(
            texto, 15.sp,
            if (focado) Color(0xFF082F49) else Color.White,
            FontWeight.Bold
        )
    }
}
