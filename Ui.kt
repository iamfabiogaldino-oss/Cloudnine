package com.fabio.cloudnine

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Text as TextoMaterialTv
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Cores (escuro padrão, claro manual; sem amarelo)
// ---------------------------------------------------------------------------

data class Paleta(
    val fundo: Color,
    val painel: Color,
    val painelSuave: Color,
    val texto: Color,
    val textoSuave: Color,
    val destaque: Color,
    val sobreDestaque: Color,
    val bordaFoco: Color,
    val claro: Boolean
)

val PaletaEscura = Paleta(
    fundo = Color(0xFF050B16),
    painel = Color(0xFF0D1B2E),
    painelSuave = Color(0xFF13263F),
    texto = Color(0xFFF1F5F9),
    textoSuave = Color(0xFF94A3B8),
    destaque = Color(0xFF38BDF8),
    sobreDestaque = Color(0xFF082F49),
    bordaFoco = Color.White,
    claro = false
)

val PaletaClara = Paleta(
    fundo = Color(0xFFAFC3CE),
    painel = Color(0xFFDCE7EC),
    painelSuave = Color(0xFFC7D8E1),
    texto = Color(0xFF10233B),
    textoSuave = Color(0xFF3D5A73),
    destaque = Color(0xFF0369A1),
    sobreDestaque = Color.White,
    bordaFoco = Color(0xFF10233B),
    claro = true
)

@Composable
fun TextoTv(
    texto: String,
    tamanho: TextUnit = 16.sp,
    cor: Color = Color.White,
    peso: FontWeight = FontWeight.Normal,
    maxLinhas: Int = Int.MAX_VALUE,
    modifier: Modifier = Modifier
) {
    TextoMaterialTv(
        text = texto,
        modifier = modifier,
        style = TextStyle(color = cor, fontSize = tamanho, fontWeight = peso),
        maxLines = maxLinhas,
        overflow = TextOverflow.Ellipsis
    )
}

/**
 * Rolagem que acompanha o focado sem brigar com ele: o item focado é trazido
 * para dentro da tela com uma margem, usando a ferramenta oficial do Compose.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RolagemSuave(conteudo: @Composable () -> Unit) {
    val especificacao = remember {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(
                offset: Float,
                size: Float,
                containerSize: Float
            ): Float {
                val margem = 48f
                return when {
                    offset < margem -> offset - margem
                    offset + size > containerSize - margem ->
                        offset + size - containerSize + margem
                    else -> 0f
                }
            }
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides especificacao) {
        conteudo()
    }
}

/** Caixa focável padrão: borda visível, leve escala, rolagem acompanha. */
@Composable
fun CaixaFocavel(
    modifier: Modifier = Modifier,
    foco: FocusRequester? = null,
    aoFocar: () -> Unit = {},
    aoClicar: () -> Unit,
    conteudo: @Composable (focado: Boolean) -> Unit
) {
    var focado by remember { mutableStateOf(false) }
    val trazer = remember { BringIntoViewRequester() }
    val escopo = rememberCoroutineScope()
    val interacao = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .zIndex(if (focado) 1f else 0f)
            .graphicsLayer {
                val escala = if (focado) 1.05f else 1f
                scaleX = escala
                scaleY = escala
            }
            .then(if (foco != null) Modifier.focusRequester(foco) else Modifier)
            .bringIntoViewRequester(trazer)
            .onFocusChanged { estado ->
                focado = estado.isFocused
                if (estado.isFocused) {
                    aoFocar()
                    escopo.launch { runCatching { trazer.bringIntoView() } }
                }
            }
            .clickable(interactionSource = interacao, indication = null) { aoClicar() }
    ) {
        conteudo(focado)
    }
}

@Composable
fun BotaoTv(
    texto: String,
    paleta: Paleta,
    modifier: Modifier = Modifier,
    foco: FocusRequester? = null,
    selecionado: Boolean = false,
    aoFocar: () -> Unit = {},
    aoClicar: () -> Unit
) {
    CaixaFocavel(modifier = modifier, foco = foco, aoFocar = aoFocar, aoClicar = aoClicar) { focado ->
        Box(
            modifier = Modifier
                .background(
                    when {
                        focado -> paleta.destaque
                        selecionado -> paleta.painelSuave
                        else -> paleta.painel
                    },
                    RoundedCornerShape(12.dp)
                )
                .border(
                    width = if (focado) 2.dp else 1.dp,
                    color = if (focado) paleta.bordaFoco else paleta.textoSuave.copy(alpha = 0.4f),
                    shape = RoundedCornerShape(12.dp)
                )
                .padding(horizontal = 18.dp, vertical = 11.dp)
        ) {
            TextoTv(
                texto, 16.sp,
                if (focado) paleta.sobreDestaque else paleta.texto,
                FontWeight.Bold
            )
        }
    }
}

@Composable
fun SeloAudio(audio: String?, paleta: Paleta) {
    if (audio == null) return
    Box(
        modifier = Modifier
            .background(Color(0xCC082F49), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        TextoTv(audio, 11.sp, Color(0xFFBAE6FD), FontWeight.Bold)
    }
}

/** Card de pôster vertical com nome embaixo, nota real e selo de áudio. */
@Composable
fun CardPoster(
    item: Item,
    paleta: Paleta,
    largura: Dp = 124.dp,
    progresso: Progresso? = null,
    foco: FocusRequester? = null,
    aoFocar: () -> Unit = {},
    aoClicar: () -> Unit
) {
    val alturaCapa = largura * 1.5f
    CaixaFocavel(
        modifier = Modifier.width(largura),
        foco = foco,
        aoFocar = aoFocar,
        aoClicar = aoClicar
    ) { focado ->
        Column(Modifier.width(largura)) {
            Box(
                modifier = Modifier
                    .size(largura, alturaCapa)
                    .clip(RoundedCornerShape(12.dp))
                    .background(paleta.painelSuave)
                    .border(
                        width = if (focado) 3.dp else 1.dp,
                        color = if (focado) paleta.bordaFoco
                        else paleta.textoSuave.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(12.dp)
                    )
            ) {
                if (item.capa.isNotEmpty()) {
                    AsyncImage(
                        model = item.capa,
                        contentDescription = item.tituloLimpo,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        TextoTv("☁", 40.sp, paleta.destaque)
                    }
                }
                Box(Modifier.align(Alignment.TopStart).padding(6.dp)) {
                    SeloAudio(item.audio, paleta)
                }
                if (progresso != null && progresso.fracao > 0f) {
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(5.dp)
                            .background(Color(0x99000000))
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth(progresso.fracao)
                                .height(5.dp)
                                .background(paleta.destaque)
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            TextoTv(item.tituloLimpo, 14.sp, paleta.texto, FontWeight.Bold, maxLinhas = 2)
            val detalhes = listOfNotNull(
                item.nota?.let { "★ %.1f".format(it) },
                item.ano.takeIf { it.isNotEmpty() },
                progresso?.takeIf { it.temporada > 0 }
                    ?.let { "T${it.temporada} · E${it.numero}" }
            ).joinToString("  ·  ")
            if (detalhes.isNotEmpty()) {
                TextoTv(detalhes, 12.sp, paleta.textoSuave, maxLinhas = 1)
            }
        }
    }
}

@Composable
fun TituloSecao(texto: String, paleta: Paleta) {
    Row(
        modifier = Modifier.padding(start = 32.dp, top = 18.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(width = 4.dp, height = 20.dp)
                .background(paleta.destaque, RoundedCornerShape(2.dp))
        )
        Spacer(Modifier.width(10.dp))
        TextoTv(texto, 19.sp, paleta.texto, FontWeight.Bold)
    }
}
