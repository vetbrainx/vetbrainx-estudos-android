package com.vetbrainx.estudos

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import com.vetbrainx.estudos.ui.FormaFolhaMedia
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import com.vetbrainx.estudos.di.AppContainer
import com.vetbrainx.estudos.domain.comum.Relogio
import com.vetbrainx.estudos.domain.usecase.ExportarDadosUseCase
import com.vetbrainx.estudos.domain.usecase.ObservarCartoesUseCase
import com.vetbrainx.estudos.domain.usecase.ObservarPlanoUseCase
import com.vetbrainx.estudos.domain.usecase.ReiniciarProgressoUseCase
import com.vetbrainx.estudos.domain.usecase.ResponderCartaoUseCase
import com.vetbrainx.estudos.domain.usecase.SalvarPlanoUseCase
import com.vetbrainx.estudos.ui.CoresDS
import com.vetbrainx.estudos.ui.Icone
import com.vetbrainx.estudos.ui.IconeDS
import com.vetbrainx.estudos.ui.LuzGuia
import com.vetbrainx.estudos.ui.ExpressaoGuia
import com.vetbrainx.estudos.ui.MovimentoDS
import com.vetbrainx.estudos.ui.TemaVetBrainX
import com.vetbrainx.estudos.ui.corAcento
import com.vetbrainx.estudos.ui.lembrarHaptico
import com.vetbrainx.estudos.ui.telas.AberturaCinematografica
import com.vetbrainx.estudos.ui.telas.TelaCartoes
import com.vetbrainx.estudos.ui.telas.TelaConquistas
import com.vetbrainx.estudos.ui.telas.TelaConstelacoes
import com.vetbrainx.estudos.ui.telas.TelaDetalheTema
import com.vetbrainx.estudos.ui.telas.TelaFoco
import com.vetbrainx.estudos.ui.telas.TelaInicio
import com.vetbrainx.estudos.ui.telas.TelaProgresso
import com.vetbrainx.estudos.ui.telas.TelaBusca
import com.vetbrainx.estudos.ui.telas.TelaEditorCartao
import com.vetbrainx.estudos.ui.telas.TelaEditorNota
import com.vetbrainx.estudos.ui.telas.TelaEstatisticas
import com.vetbrainx.estudos.ui.telas.TelaNotas
import com.vetbrainx.estudos.ui.telas.TelaPlanejamento
import com.vetbrainx.estudos.ui.telas.TelaVirada
import com.vetbrainx.estudos.ui.estudos.tagsConhecidas
import com.vetbrainx.estudos.ui.estudos.temasConhecidos
import com.vetbrainx.estudos.ui.lembrarMovimentoReduzido
import com.vetbrainx.estudos.ui.transicaoTela
import com.vetbrainx.estudos.ui.estudos.EstudosViewModel
import com.vetbrainx.estudos.ui.navegacao.Rota
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * VetBrainX Estudos — app Android original em Kotlin + Jetpack Compose.
 *
 * Para qualquer estudante: cartões de repetição espaçada guiados pela
 * dupla Luz (pata branca, calma/foco) e Lua (coelha preta, ritmo/
 * constância), em nanquim e aquarela do DS Humano v2. Sem conta, sem
 * nuvem, sem anúncio: posse vitalícia do conhecimento e dos dados.
 *
 * Arquitetura: AppContainer (DI manual) -> EstudosViewModel (StateFlow).
 * Esta casca só lê o estado, manda intenções e desenha a navegação:
 * quatro abas de topo (rota no ViewModel) + telas empurradas (editor de
 * cartões, busca viva, notas, estatísticas, planejamento, detalhe do
 * tema, foco, conquistas, virada) com voltar do sistema e estado
 * salvável. Exportação e importação vivem no seletor de arquivos (SAF):
 * posse vitalícia na prática, sem permissão e sem nuvem.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TemaVetBrainX {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppEstudos()
                }
            }
        }
    }
}

/** Abas de topo com ícone próprio desenhado em código (sem glifo genérico). */
enum class Aba(val rotulo: String, val icone: IconeDS, val rota: Rota) {
    INICIO("Início", IconeDS.INICIO, Rota.INICIO),
    CARTOES("Cartões", IconeDS.CARTOES, Rota.CARTOES),
    PROGRESSO("Progresso", IconeDS.PROGRESSO, Rota.PROGRESSO),
    CONSTELACOES("Constelações", IconeDS.CONSTELACOES, Rota.CONSTELACOES);

    companion object {
        fun de(rota: Rota): Aba = entries.first { it.rota == rota }
    }
}

/** Telas empurradas sobre as abas (autoria, análise e experiências). */
private sealed interface TelaEmpurrada {
    data class DetalheTema(val tema: String) : TelaEmpurrada
    data object Foco : TelaEmpurrada
    data object Conquistas : TelaEmpurrada
    data object Virada : TelaEmpurrada
    data class EditorCartao(val cartaoId: Int?, val temaInicial: String = "") :
        TelaEmpurrada
    data object Busca : TelaEmpurrada
    data class Notas(val temaInicial: String = "") : TelaEmpurrada
    data class EditorNota(val notaId: Int?, val temaInicial: String = "") :
        TelaEmpurrada
    data object Estatisticas : TelaEmpurrada
    data object Planejamento : TelaEmpurrada
}

private fun codificarTexto(texto: String): String =
    java.net.URLEncoder.encode(texto, "UTF-8")

private fun decodificarTexto(texto: String): String =
    runCatching { java.net.URLDecoder.decode(texto, "UTF-8") }
        .getOrDefault(texto)

/** Codificação da tela empurrada para sobreviver à rotação/processo. */
private fun TelaEmpurrada?.codificar(): String = when (this) {
    null -> ""
    is TelaEmpurrada.DetalheTema -> "detalhe:${codificarTexto(tema)}"
    TelaEmpurrada.Foco -> "foco"
    TelaEmpurrada.Conquistas -> "conquistas"
    TelaEmpurrada.Virada -> "virada"
    is TelaEmpurrada.EditorCartao ->
        "editor-cartao:${cartaoId ?: ""}:${codificarTexto(temaInicial)}"
    TelaEmpurrada.Busca -> "busca"
    is TelaEmpurrada.Notas -> "notas:${codificarTexto(temaInicial)}"
    is TelaEmpurrada.EditorNota ->
        "editor-nota:${notaId ?: ""}:${codificarTexto(temaInicial)}"
    TelaEmpurrada.Estatisticas -> "estatisticas"
    TelaEmpurrada.Planejamento -> "planejamento"
}

private fun decodificarTela(codigo: String): TelaEmpurrada? {
    if (codigo.isBlank()) return null
    val partes = codigo.split(":", limit = 3)
    return when (partes[0]) {
        "detalhe" -> TelaEmpurrada.DetalheTema(
            decodificarTexto(partes.getOrElse(1) { "" })
        )
        "foco" -> TelaEmpurrada.Foco
        "conquistas" -> TelaEmpurrada.Conquistas
        "virada" -> TelaEmpurrada.Virada
        "editor-cartao" -> TelaEmpurrada.EditorCartao(
            partes.getOrNull(1)?.toIntOrNull(),
            decodificarTexto(partes.getOrElse(2) { "" })
        )
        "busca" -> TelaEmpurrada.Busca
        "notas" -> TelaEmpurrada.Notas(
            decodificarTexto(
                codigo.removePrefix("notas:")
                    .takeIf { codigo.contains(':') } ?: ""
            )
        )
        "editor-nota" -> TelaEmpurrada.EditorNota(
            partes.getOrNull(1)?.toIntOrNull(),
            decodificarTexto(partes.getOrElse(2) { "" })
        )
        "estatisticas" -> TelaEmpurrada.Estatisticas
        "planejamento" -> TelaEmpurrada.Planejamento
        else -> null
    }
}

@Composable
fun AppEstudos() {
    val contexto = LocalContext.current
    val container = remember { AppContainer(contexto) }
    // Fábrica local que injeta também o repositório ampliado (editor,
    // busca, notas, importação, Virada). Quando o AppContainer passar a
    // injetá-lo, esta fábrica volta a ser a do container sem mudar a UI.
    val fabrica = remember(container) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(
                modelClass: Class<T>,
                extras: CreationExtras
            ): T {
                require(modelClass.isAssignableFrom(EstudosViewModel::class.java)) {
                    "Fábrica só cria EstudosViewModel: $modelClass"
                }
                val repo = container.repositorio
                return EstudosViewModel(
                    inicializar = { repo.inicializar() },
                    observarCartoes = ObservarCartoesUseCase(repo),
                    observarPlano = ObservarPlanoUseCase(repo),
                    responderCartao = ResponderCartaoUseCase(repo),
                    reiniciarProgresso = ReiniciarProgressoUseCase(repo),
                    salvarPlano = SalvarPlanoUseCase(repo),
                    exportarDados = ExportarDadosUseCase(),
                    relogio = Relogio.SISTEMA,
                    savedStateHandle = extras.createSavedStateHandle(),
                    repositorio = repo
                ) as T
            }
        }
    }
    val viewModel: EstudosViewModel = viewModel(factory = fabrica)
    val estado by viewModel.estado.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val escopo = rememberCoroutineScope()
    var aberturaConcluida by rememberSaveable { mutableStateOf(false) }
    var codigoEmpurrada by rememberSaveable { mutableStateOf("") }
    val empurrada = decodificarTela(codigoEmpurrada)
    fun empurrar(tela: TelaEmpurrada?) {
        codigoEmpurrada = tela.codificar()
    }

    LaunchedEffect(estado.mensagemErro) {
        estado.mensagemErro?.let { mensagem ->
            snackbarHostState.showSnackbar(mensagem)
            viewModel.limparErro()
        }
    }
    LaunchedEffect(estado.mensagemSucesso) {
        estado.mensagemSucesso?.let { mensagem ->
            snackbarHostState.showSnackbar(mensagem)
            viewModel.limparSucesso()
        }
    }

    // Posse vitalícia na prática: exportação livre pelo seletor de
    // arquivos do sistema (SAF). O conteúdo nasce no domínio; aqui só
    // gravamos onde a pessoa escolher. Sem permissão, sem nuvem.
    val gravadorExportacao = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val pendente = estado.exportacaoPendente
        if (uri != null && pendente != null) {
            escopo.launch {
                val gravou = withContext(Dispatchers.IO) {
                    runCatching {
                        contexto.contentResolver.openOutputStream(uri)?.use { saida ->
                            saida.write(pendente.conteudo.toByteArray(Charsets.UTF_8))
                        } ?: error("sem fluxo de saída")
                    }.isSuccess
                }
                snackbarHostState.showSnackbar(
                    if (gravou) {
                        "Dados exportados. São seus, para sempre."
                    } else {
                        "Não consegui gravar o arquivo. Tente de novo, sem pressa."
                    }
                )
            }
        }
        viewModel.consumirExportacao()
    }
    LaunchedEffect(estado.exportacaoPendente) {
        estado.exportacaoPendente?.let { pendente ->
            gravadorExportacao.launch(pendente.nomeArquivo)
        }
    }

    // Importação pelo mesmo seletor: a pessoa escolhe o JSON, o app lê
    // aqui mesmo e soma ao baralho. Nada sai do aparelho.
    val leitorImportacao = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            escopo.launch {
                // Teto de leitura alinhado ao repositório (10M de
                // caracteres): arquivo maior é recusado com aviso —
                // nunca truncado em silêncio virando "JSON inválido".
                val leitura = withContext(Dispatchers.IO) {
                    runCatching {
                        contexto.contentResolver.openInputStream(uri)
                            ?.use { entrada ->
                                val limiteBytes = 20_000_000
                                val buffer = ByteArray(8192)
                                val saida = java.io.ByteArrayOutputStream()
                                var total = 0
                                var excedeu = false
                                while (true) {
                                    val lidos = entrada.read(buffer)
                                    if (lidos < 0) break
                                    total += lidos
                                    if (total > limiteBytes) {
                                        excedeu = true
                                        break
                                    }
                                    saida.write(buffer, 0, lidos)
                                }
                                if (excedeu) {
                                    null to true
                                } else {
                                    saida.toByteArray()
                                        .toString(Charsets.UTF_8) to false
                                }
                            }
                    }.getOrNull()
                }
                val texto = leitura?.first
                when {
                    leitura?.second == true ->
                        snackbarHostState.showSnackbar(
                            "Arquivo grande demais para importar de uma " +
                                "vez. Nada foi importado."
                        )
                    texto == null ->
                        snackbarHostState.showSnackbar(
                            "Não consegui ler esse arquivo. Nada foi importado."
                        )
                    else -> viewModel.importarJson(texto)
                }
            }
        }
    }
    fun importar() {
        leitorImportacao.launch(
            arrayOf("application/json", "text/plain", "text/*", "*/*")
        )
    }

    if (!aberturaConcluida) {
        AberturaCinematografica(aoTerminar = { aberturaConcluida = true })
        return
    }

    BackHandler(enabled = empurrada != null) { empurrar(null) }

    val temas = remember(estado.cartoes, estado.notas) {
        temasConhecidos(estado.cartoes, estado.notas)
    }
    val tags = remember(estado.cartoes) { tagsConhecidas(estado.cartoes) }
    val agora = System.currentTimeMillis()

    Scaffold(
        snackbarHost = {
            SnackbarHost(snackbarHostState) { dados ->
                // Recado em papel do DS, não no cinza genérico.
                Snackbar(
                    snackbarData = dados,
                    shape = FormaFolhaMedia,
                    containerColor = MaterialTheme.colorScheme
                        .inverseSurface,
                    contentColor = MaterialTheme.colorScheme
                        .inverseOnSurface,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (empurrada == null) {
                BarraInferior(
                    abaAtual = Aba.de(estado.rota),
                    vencidos = estado.cartoes.count {
                        !it.suspenso && !it.novo && it.vencido(agora)
                    },
                    aoSelecionar = { viewModel.selecionarRota(it.rota) }
                )
            }
        }
    ) { margens ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(margens)
                // Atalhos globais de teclado físico (não atrapalham a
                // digitação: todos exigem Ctrl).
                .onPreviewKeyEvent { evento ->
                    if (evento.type != KeyEventType.KeyDown ||
                        !evento.isCtrlPressed
                    ) {
                        return@onPreviewKeyEvent false
                    }
                    when (evento.key) {
                        Key.K, Key.F -> {
                            empurrar(TelaEmpurrada.Busca)
                            true
                        }
                        Key.N -> {
                            empurrar(TelaEmpurrada.EditorCartao(null))
                            true
                        }
                        Key.One -> {
                            empurrar(null)
                            viewModel.selecionarRota(Rota.INICIO)
                            true
                        }
                        Key.Two -> {
                            empurrar(null)
                            viewModel.selecionarRota(Rota.CARTOES)
                            true
                        }
                        Key.Three -> {
                            empurrar(null)
                            viewModel.selecionarRota(Rota.PROGRESSO)
                            true
                        }
                        Key.Four -> {
                            empurrar(null)
                            viewModel.selecionarRota(Rota.CONSTELACOES)
                            true
                        }
                        else -> false
                    }
                }
        ) {
            val movimentoReduzido = lembrarMovimentoReduzido()
            if (estado.carregando) {
                Carregando()
            } else {
                // Uma transição só, com direção: empurrar avança,
                // voltar recua, aba segue a ordem da barra. Antes,
                // abas e empurradas em ramos separados faziam abrir/
                // voltar ser corte seco.
                AnimatedContent(
                    targetState = (empurrada ?: Aba.de(estado.rota)) as Any,
                    transitionSpec = {
                        val paraFrente = when {
                            targetState is TelaEmpurrada -> true
                            initialState is TelaEmpurrada -> false
                            else -> (targetState as Aba).ordinal >=
                                (initialState as Aba).ordinal
                        }
                        transicaoTela(
                            paraFrente = paraFrente,
                            movimentoReduzido = movimentoReduzido
                        )
                    },
                    label = "navegação"
                ) { destino ->
                    when (destino) {
                        is TelaEmpurrada -> when (destino) {
                        is TelaEmpurrada.DetalheTema -> TelaDetalheTema(
                            tema = destino.tema,
                            cartoes = estado.cartoes,
                            aoVoltar = { empurrar(null) },
                            aoRevisar = {
                                empurrar(null)
                                viewModel.selecionarRota(Rota.CARTOES)
                            },
                            aoNovoCartao = {
                                empurrar(
                                    TelaEmpurrada.EditorCartao(null, destino.tema)
                                )
                            },
                            aoNotasDoTema = {
                                empurrar(TelaEmpurrada.Notas(destino.tema))
                            },
                            aoEditarCartao = { cartao ->
                                empurrar(TelaEmpurrada.EditorCartao(cartao.id))
                            },
                            aoAlternarFavorito = viewModel::alternarFavorito,
                            aoAlternarSuspenso = viewModel::alternarSuspenso
                        )
                        TelaEmpurrada.Foco -> TelaFoco(
                            tamanhoFila = estado.cartoes.count {
                                !it.suspenso && it.vencido(agora)
                            },
                            aoVoltar = { empurrar(null) },
                            aoRevisar = {
                                empurrar(null)
                                viewModel.selecionarRota(Rota.CARTOES)
                            }
                        )
                        TelaEmpurrada.Conquistas -> TelaConquistas(
                            cartoes = estado.cartoes,
                            aoVoltar = { empurrar(null) }
                        )
                        TelaEmpurrada.Virada -> TelaVirada(
                            cartoes = estado.cartoes,
                            aoVoltar = { empurrar(null) },
                            aoRevisar = {
                                empurrar(null)
                                viewModel.selecionarRota(Rota.CARTOES)
                            },
                            virada = estado.virada,
                            processando = estado.processando,
                            aoSalvarDeclaracao = viewModel::salvarDeclaracaoVirada,
                            aoVerificar = viewModel::registrarVerificacaoVirada
                        )
                        is TelaEmpurrada.EditorCartao -> {
                            val original = destino.cartaoId?.let { id ->
                                estado.cartoes.firstOrNull { it.id == id }
                            }
                            TelaEditorCartao(
                                original = original,
                                temasExistentes = temas,
                                tagsExistentes = tags,
                                processando = estado.processando,
                                temaInicial = destino.temaInicial,
                                aoVoltar = { empurrar(null) },
                                aoSalvar = { frente, verso, tema, explicacao,
                                    dificuldade, tagsCartao, favorito, suspenso ->
                                    viewModel.salvarCartao(
                                        original, frente, verso, tema, explicacao,
                                        dificuldade, tagsCartao, favorito, suspenso
                                    ) { sucesso ->
                                        if (sucesso) empurrar(null)
                                    }
                                },
                                aoExcluir = { cartao ->
                                    viewModel.excluirCartao(cartao) { sucesso ->
                                        if (sucesso) empurrar(null)
                                    }
                                }
                            )
                        }
                        TelaEmpurrada.Busca -> TelaBusca(
                            consulta = estado.consultaBusca,
                            resultados = estado.resultadosBusca,
                            buscando = estado.buscando,
                            filtro = estado.filtroCartoes,
                            temas = temas,
                            tags = tags,
                            agoraMillis = agora,
                            aoVoltar = {
                                viewModel.limparBusca()
                                empurrar(null)
                            },
                            aoBuscar = viewModel::buscar,
                            aoMudarFiltro = viewModel::selecionarFiltro,
                            aoAbrirCartao = { cartao ->
                                empurrar(TelaEmpurrada.EditorCartao(cartao.id))
                            },
                            aoAlternarFavorito = viewModel::alternarFavorito,
                            aoAlternarSuspenso = viewModel::alternarSuspenso,
                            aoNovoCartao = {
                                empurrar(TelaEmpurrada.EditorCartao(null))
                            }
                        )
                        is TelaEmpurrada.Notas -> TelaNotas(
                            notas = estado.notas,
                            temaInicial = destino.temaInicial,
                            aoVoltar = { empurrar(null) },
                            aoNovaNota = {
                                empurrar(
                                    TelaEmpurrada.EditorNota(null, destino.temaInicial)
                                )
                            },
                            aoAbrirNota = { nota ->
                                empurrar(TelaEmpurrada.EditorNota(nota.id))
                            },
                            aoAlternarFixada = viewModel::alternarFixada,
                            aoExcluirNota = { nota ->
                                viewModel.excluirNota(nota)
                            }
                        )
                        is TelaEmpurrada.EditorNota -> {
                            val original = destino.notaId?.let { id ->
                                estado.notas.firstOrNull { it.id == id }
                            }
                            TelaEditorNota(
                                original = original,
                                temasExistentes = temas,
                                processando = estado.processando,
                                temaInicial = destino.temaInicial,
                                aoVoltar = {
                                    empurrar(TelaEmpurrada.Notas(destino.temaInicial))
                                },
                                aoSalvar = { titulo, corpo, tema, fixada ->
                                    viewModel.salvarNota(
                                        original, titulo, corpo, tema, fixada
                                    ) { sucesso ->
                                        if (sucesso) {
                                            empurrar(
                                                TelaEmpurrada.Notas(destino.temaInicial)
                                            )
                                        }
                                    }
                                },
                                aoExcluir = { nota ->
                                    viewModel.excluirNota(nota) { sucesso ->
                                        if (sucesso) {
                                            empurrar(
                                                TelaEmpurrada.Notas(destino.temaInicial)
                                            )
                                        }
                                    }
                                }
                            )
                        }
                        TelaEmpurrada.Estatisticas -> TelaEstatisticas(
                            cartoes = estado.cartoes,
                            plano = estado.plano,
                            aoVoltar = { empurrar(null) },
                            aoRevisar = {
                                empurrar(null)
                                viewModel.selecionarRota(Rota.CARTOES)
                            },
                            aoAbrirTema = { tema ->
                                empurrar(TelaEmpurrada.DetalheTema(tema))
                            }
                        )
                        TelaEmpurrada.Planejamento -> TelaPlanejamento(
                            cartoes = estado.cartoes,
                            plano = estado.plano,
                            agenda = estado.agenda,
                            aoVoltar = { empurrar(null) },
                            aoDefinirPlano = viewModel::definirPlano,
                            aoRevisar = {
                                empurrar(null)
                                viewModel.selecionarRota(Rota.CARTOES)
                            }
                        )
                        }
                        is Aba -> when (destino) {
                        Aba.INICIO -> TelaInicio(
                            cartoes = estado.cartoes,
                            resumo = estado.resumo,
                            revisadosNaSessao = estado.revisadosNaSessao,
                            aoRevisar = { viewModel.selecionarRota(Rota.CARTOES) },
                            aoFoco = { empurrar(TelaEmpurrada.Foco) },
                            aoVirada = { empurrar(TelaEmpurrada.Virada) },
                            planoEstudo = estado.plano,
                            totalNotas = estado.notas.size,
                            aoBuscar = { empurrar(TelaEmpurrada.Busca) },
                            aoNotas = { empurrar(TelaEmpurrada.Notas()) },
                            aoNovoCartao = {
                                empurrar(TelaEmpurrada.EditorCartao(null))
                            },
                            aoPlanejamento = {
                                empurrar(TelaEmpurrada.Planejamento)
                            }
                        )
                        Aba.CARTOES -> TelaCartoes(
                            cartoes = estado.cartoes,
                            revisadosNaSessao = estado.revisadosNaSessao,
                            aoResponder = { cartao, acertou, tempoMillis ->
                                viewModel.responder(
                                    cartao, acertou, tempoMillis
                                )
                            },
                            aoResponderDesempenho =
                                viewModel::responderDesempenho,
                            revisao = estado.revisao,
                            aoDeclararConfianca =
                                viewModel::declararConfianca,
                            aoConsumirRetorno =
                                viewModel::consumirRetornoRevisao,
                            filtro = estado.filtroCartoes,
                            aoMudarFiltro = viewModel::selecionarFiltro,
                            aoNovoCartao = {
                                empurrar(TelaEmpurrada.EditorCartao(null))
                            },
                            aoBuscar = { empurrar(TelaEmpurrada.Busca) },
                            aoEditarCartao = { cartao ->
                                empurrar(TelaEmpurrada.EditorCartao(cartao.id))
                            },
                            aoAlternarFavorito = viewModel::alternarFavorito,
                            aoAlternarSuspenso = viewModel::alternarSuspenso
                        )
                        Aba.PROGRESSO -> TelaProgresso(
                            cartoes = estado.cartoes,
                            resumo = estado.resumo,
                            aoReiniciar = { viewModel.reiniciar() },
                            aoConquistas = { empurrar(TelaEmpurrada.Conquistas) },
                            aoExportar = { formato -> viewModel.exportar(formato) },
                            aoEstatisticas = {
                                empurrar(TelaEmpurrada.Estatisticas)
                            },
                            aoPlanejamento = {
                                empurrar(TelaEmpurrada.Planejamento)
                            },
                            aoImportar = { importar() },
                            processando = estado.processando
                        )
                        Aba.CONSTELACOES -> TelaConstelacoes(
                            cartoes = estado.cartoes,
                            aoAbrirTema = { tema ->
                                empurrar(TelaEmpurrada.DetalheTema(tema))
                            },
                            totalNotas = estado.notas.size,
                            aoNotas = { empurrar(TelaEmpurrada.Notas()) },
                            aoNovaNota = {
                                empurrar(TelaEmpurrada.EditorNota(null))
                            },
                            aoNovoCartao = {
                                empurrar(TelaEmpurrada.EditorCartao(null))
                            }
                        )
                        }
                    }
                }
            }
        }
    }
}


/** Carregando com a Luz serena: espera com calma, sem spinner genérico. */
@Composable
private fun Carregando() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = "Carregando seu estudo"
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.clearAndSetSemantics { }
        ) {
            LuzGuia(tamanho = 110, expressao = ExpressaoGuia.SERENA)
            Text(
                text = "Preparando seus cartões…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Barra inferior de papel: ícone próprio, pílula de aguada no item ativo,
 * selo com a fila do dia em Cartões, alvo generoso e estado anunciado.
 */
@Composable
private fun BarraInferior(
    abaAtual: Aba,
    vencidos: Int,
    aoSelecionar: (Aba) -> Unit
) {
    val haptico = lembrarHaptico()
    val escuro = com.vetbrainx.estudos.ui.temaEscuroAtivo()
    val reduzido = lembrarMovimentoReduzido()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        // Fio só no topo: borda nos quatro lados marcava as laterais.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 1.dp)
                .background(
                    if (escuro) CoresDS.Sepia800 else CoresDS.Sepia200
                )
        )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .selectableGroup()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Aba.entries.forEach { aba ->
            val selecionada = aba == abaAtual
            val escala by animateFloatAsState(
                targetValue = if (selecionada) 1.08f else 1f,
                animationSpec = tween(
                    if (reduzido) 1 else MovimentoDS.BASE,
                    easing = MovimentoDS.Papel
                ),
                label = "ícone da aba"
            )
            var abaFocada by remember(aba) { mutableStateOf(false) }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        if (selecionada) {
                            if (escuro) CoresDS.Argila900 else CoresDS.Argila100
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    )
                    .then(
                        if (abaFocada) {
                            Modifier.border(
                                2.dp, corAcento(), RoundedCornerShape(18.dp)
                            )
                        } else {
                            Modifier
                        }
                    )
                    .onFocusChanged { abaFocada = it.isFocused }
                    .clickable(
                        interactionSource = remember(aba) {
                            androidx.compose.foundation.interaction
                                .MutableInteractionSource()
                        },
                        indication = null,
                        role = Role.Tab
                    ) {
                        haptico.toque()
                        aoSelecionar(aba)
                    }
                    .padding(vertical = 7.dp)
                    .semantics {
                        selected = selecionada
                        stateDescription =
                            if (selecionada) "aba selecionada" else "aba"
                        contentDescription = aba.rotulo +
                            if (aba == Aba.CARTOES && vencidos > 0) {
                                ", $vencidos cartões para revisar"
                            } else {
                                ""
                            }
                    }
            ) {
                Box(contentAlignment = Alignment.TopEnd) {
                    Icone(
                        tipo = aba.icone,
                        tamanho = 25,
                        preenchido = selecionada,
                        cor = if (selecionada) {
                            corAcento()
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        detalhe = if (selecionada) {
                            corAcento()
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        },
                        modifier = Modifier.graphicsLayer {
                            scaleX = escala
                            scaleY = escala
                        }
                    )
                    if (aba == Aba.CARTOES && vencidos > 0) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 19.dp)
                                .padding(horizontal = 1.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (escuro) CoresDS.Argila400 else CoresDS.Argila600
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (vencidos > 99) {
                                    "99+"
                                } else {
                                    vencidos.toString()
                                },
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(
                                    horizontal = 5.dp
                                ),
                                color = if (escuro) CoresDS.Sepia950 else androidx.compose.ui.graphics.Color.White,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                Text(
                    // Quebra sem elidir com fonte grande; a barra
                    // cresce um pouco e o nome continua inteiro.
                    text = aba.rotulo,
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    color = if (selecionada) {
                        corAcento()
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
    }
}

@Preview(showBackground = true)
@Composable
fun PreviaAppEstudos() {
    TemaVetBrainX {
        AppEstudos()
    }
}
