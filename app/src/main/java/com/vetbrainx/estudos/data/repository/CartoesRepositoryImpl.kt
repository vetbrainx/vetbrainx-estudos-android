package com.vetbrainx.estudos.data.repository

import com.vetbrainx.estudos.data.BaralhoPadrao
import com.vetbrainx.estudos.data.local.CartaoDao
import com.vetbrainx.estudos.data.local.CodificadorTags
import com.vetbrainx.estudos.data.local.FonteProgressoLegado
import com.vetbrainx.estudos.data.local.MetadadoDao
import com.vetbrainx.estudos.data.local.MetadadoEntity
import com.vetbrainx.estudos.data.local.MigracaoLegado
import com.vetbrainx.estudos.data.local.NotaDao
import com.vetbrainx.estudos.data.local.PlanoDao
import com.vetbrainx.estudos.data.local.RevisaoDao
import com.vetbrainx.estudos.data.local.TransacaoBanco
import com.vetbrainx.estudos.data.local.TransacaoDireta
import com.vetbrainx.estudos.data.local.ViradaDao
import com.vetbrainx.estudos.data.local.ViradaEntity
import com.vetbrainx.estudos.data.local.paraDominio
import com.vetbrainx.estudos.data.local.paraEntidade
import com.vetbrainx.estudos.domain.AvaliacaoResposta
import com.vetbrainx.estudos.domain.CalibracaoEstudo
import com.vetbrainx.estudos.domain.BuscaSemantica
import com.vetbrainx.estudos.domain.ConsultaBusca
import com.vetbrainx.estudos.domain.RedeConhecimento
import com.vetbrainx.estudos.domain.RedeConhecimentoBuilder
import com.vetbrainx.estudos.domain.Desempenho
import com.vetbrainx.estudos.domain.PontuadorBusca
import com.vetbrainx.estudos.domain.comum.ErroEstudo
import com.vetbrainx.estudos.domain.comum.Relogio
import com.vetbrainx.estudos.domain.comum.Resultado
import com.vetbrainx.estudos.domain.exportacao.ImportadorDados
import com.vetbrainx.estudos.domain.exportacao.RelatorioImportacao
import com.vetbrainx.estudos.domain.model.EstadoProgresso
import com.vetbrainx.estudos.domain.model.EstadoVirada
import com.vetbrainx.estudos.domain.model.Flashcard
import com.vetbrainx.estudos.domain.model.Nota
import com.vetbrainx.estudos.domain.model.PlanoEstudo
import com.vetbrainx.estudos.domain.model.RegistroRevisao
import com.vetbrainx.estudos.domain.model.VerificacaoVirada
import com.vetbrainx.estudos.domain.model.comProgresso
import com.vetbrainx.estudos.domain.repository.CartoesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Implementação Room do repositório.
 *
 * Garantias:
 *  - semeadura esperta: primeira abertura importa o progresso legado;
 *    aberturas seguintes semeiam só os cartões novos do baralho padrão
 *    (ids nunca semeados, registrados em metadados) — progresso,
 *    edições e exclusões da pessoa nunca são desfeitos;
 *  - toda escrita é serializada por mutex: dois toques rápidos não
 *    sobrescrevem um ao outro, e id novo nunca colide;
 *  - escrita em mais de uma tabela (semeadura, importação, Virada) é
 *    uma transação só ([transacao]): ou grava tudo, ou nada — e os
 *    Flows só emitem o estado final;
 *  - o resíduo legado (SharedPreferences) só é limpo DEPOIS que a
 *    transação que o importou confirma; falha antes disso não perde
 *    o progresso antigo, e a próxima abertura tenta de novo;
 *  - editar conteúdo preserva o progresso persistido; responder cartão
 *    suspenso é recusado com erro de domínio;
 *  - toda resposta grava o evento no histórico na mesma transação do
 *    reagendamento, com a fotografia do progresso anterior: dias
 *    estudados são reais e desfazer a última resposta é exato;
 *  - tema e tags são canonizados contra a grafia já existente
 *    ("matematica" não vira uma segunda estrela ao lado de
 *    "Matemática"); exclusão tem desfazer com o mesmo id/progresso;
 *  - importar nunca apaga nada, ignora inválidos/duplicados e devolve
 *    relatório número a número (JSON, CSV e TSV/Anki pelo conteúdo);
 *  - toda falha vira [Resultado.Falha] com erro de domínio — exceção
 *    crua nunca chega à UI (cancelamento, porém, sempre propaga);
 *  - Flows de observação são frios, deduplicados
 *    (distinctUntilChanged) e mapeados/pontuados fora da thread de
 *    quem coleta ([dispatcherComputacao]): a tela nunca paga a
 *    normalização da busca nem a conversão entidade→domínio.
 *
 * Seguro para chamar de qualquer dispatcher, concorrentemente.
 */
class CartoesRepositoryImpl(
    private val cartaoDao: CartaoDao,
    private val planoDao: PlanoDao,
    private val notaDao: NotaDao,
    private val viradaDao: ViradaDao,
    private val metadadoDao: MetadadoDao,
    private val revisaoDao: RevisaoDao,
    private val progressoLegado: FonteProgressoLegado,
    private val baralhoSemente: List<Flashcard> = BaralhoPadrao.cartoes,
    private val relogio: Relogio = Relogio.SISTEMA,
    private val dispatcherIo: CoroutineDispatcher = Dispatchers.IO,
    private val dispatcherComputacao: CoroutineDispatcher = Dispatchers.Default,
    private val transacao: TransacaoBanco = TransacaoDireta
) : CartoesRepository {

    init {
        // Semente com id repetido é erro de programação: falha na
        // construção, não como cartão sumindo em silêncio na semeadura.
        val ids = baralhoSemente.map { it.id }
        require(ids.size == ids.toSet().size) {
            "baralho semente com ids duplicados"
        }
    }

    private val mutex = Mutex()

    /** Campos normalizados de busca reaproveitados entre consultas. */
    private val cacheBusca = CacheBusca()

    /** Só é lido/escrito dentro do [mutex]; dispensa @Volatile. */
    private var inicializado = false

    override suspend fun inicializar(): Resultado<Unit> = executar {
        mutex.withLock {
            if (!inicializado) {
                val limparLegado = transacao.executar { semear() }
                inicializado = true
                // Só depois do commit: se a transação falhar, o legado
                // continua lá para a próxima tentativa. E se a limpeza
                // em si falhar, é resíduo inofensivo — o registro de
                // semeadura já existe e o legado nunca é reaplicado.
                if (limparLegado) {
                    runCatching { progressoLegado.limpar() }
                }
            }
        }
    }

    /**
     * Semeia os ids do padrão que nunca foram semeados e devolve se o
     * resíduo legado deve ser limpo (registro de semeadura era ausente).
     * Na primeiríssima abertura (banco vazio, sem registro) importa
     * também o progresso legado; em upgrade com banco já povoado, o
     * legado é só resíduo e não é reaplicado. Cartão padrão excluído
     * pela pessoa consta como semeado e não ressuscita; cartão padrão
     * editado nunca é sobrescrito (inserção é IGNORE por id).
     * Roda dentro da transação de [inicializar].
     */
    private suspend fun semear(): Boolean {
        val registro = MetadadoEntity.decodificarIds(
            metadadoDao.buscar(MetadadoEntity.CHAVE_IDS_SEMEADOS)
        )
        val idsSemeados = registro ?: emptySet()
        val novos = baralhoSemente.filter { it.id !in idsSemeados }
        if (novos.isNotEmpty()) {
            val primeiraAbertura = registro == null && cartaoDao.contar() == 0
            val aInserir = if (primeiraAbertura) {
                MigracaoLegado.aplicar(novos, progressoLegado.ler())
            } else {
                novos
            }
            cartaoDao.inserirSeAusentes(aInserir.map { it.paraEntidade() })
        }
        val todosSemeados = idsSemeados + baralhoSemente.map { it.id }
        if (registro == null || todosSemeados != idsSemeados) {
            metadadoDao.salvar(
                MetadadoEntity(
                    chave = MetadadoEntity.CHAVE_IDS_SEMEADOS,
                    valor = MetadadoEntity.codificarIds(todosSemeados)
                )
            )
        }
        return registro == null
    }

    override fun observarCartoes(): Flow<List<Flashcard>> =
        cartaoDao.observarTodos()
            .map { entidades -> entidades.map { it.paraDominio() } }
            .distinctUntilChanged()
            .flowOn(dispatcherComputacao)

    override suspend fun responder(
        cartaoId: Int,
        acertou: Boolean,
        agoraMillis: Long
    ): Resultado<Flashcard> = executar {
        validarInstante(agoraMillis)
        mutex.withLock {
            val atual = cartaoDao.buscarPorId(cartaoId)?.paraDominio()
                ?: throw ErroEstudo.CartaoNaoEncontrado(cartaoId)
            // Suspenso está fora da revisão por decisão da pessoa:
            // responder por cima desfaria essa decisão em silêncio.
            if (atual.suspenso) throw ErroEstudo.CartaoSuspenso(cartaoId)
            val atualizado = atual.responder(acertou, agoraMillis)
            transacao.executar {
                atualizarOuFalhar(atualizado)
                registrarRevisao(
                    anterior = atual,
                    atualizado = atualizado,
                    desempenho = if (acertou) {
                        Desempenho.ACERTOU
                    } else {
                        Desempenho.ERROU
                    },
                    confiancaDeclarada = 0,
                    tempoRespostaMillis = 0L,
                    agoraMillis = agoraMillis
                )
            }
            atualizado
        }
    }

    override suspend fun responderAdaptativo(
        cartaoId: Int,
        avaliacao: AvaliacaoResposta,
        agoraMillis: Long
    ): Resultado<Flashcard> = executar {
        validarInstante(agoraMillis)
        mutex.withLock {
            val atual = cartaoDao.buscarPorId(cartaoId)?.paraDominio()
                ?: throw ErroEstudo.CartaoNaoEncontrado(cartaoId)
            if (atual.suspenso) throw ErroEstudo.CartaoSuspenso(cartaoId)
            // Perfil de ANTES desta resposta (a resposta não calibra o
            // próprio prazo), lido dentro do mutex: consistente com o
            // cartão que está sendo respondido.
            val perfil = CalibracaoEstudo.perfil(
                cartaoDao.listarTodos().map { it.paraDominio() }
            )
            val atualizado = atual.responderAdaptativo(
                avaliacao, agoraMillis, perfil
            ).first
            transacao.executar {
                atualizarOuFalhar(atualizado)
                registrarRevisao(
                    anterior = atual,
                    atualizado = atualizado,
                    desempenho = avaliacao.desempenho,
                    confiancaDeclarada = avaliacao.confiancaLimitada,
                    tempoRespostaMillis =
                        avaliacao.tempoRespostaMillis?.coerceAtLeast(0L) ?: 0L,
                    agoraMillis = agoraMillis
                )
            }
            atualizado
        }
    }

    /** Evento do histórico, na transação de quem responde. */
    private suspend fun registrarRevisao(
        anterior: Flashcard,
        atualizado: Flashcard,
        desempenho: Desempenho,
        confiancaDeclarada: Int,
        tempoRespostaMillis: Long,
        agoraMillis: Long
    ) {
        revisaoDao.inserir(
            RegistroRevisao(
                cartaoId = atualizado.id,
                instanteMillis = agoraMillis,
                desempenho = desempenho,
                confiancaDeclarada = confiancaDeclarada,
                tempoRespostaMillis = tempoRespostaMillis,
                intervaloAntesDias = anterior.intervaloDias,
                intervaloDepoisDias = atualizado.intervaloDias,
                proximaRevisaoMillis = atualizado.proximaRevisaoMillis,
                estadoAnterior = EstadoProgresso.de(anterior)
            ).paraEntidade()
        )
    }

    override suspend fun reiniciarProgresso(): Resultado<Unit> = executar {
        mutex.withLock {
            // Reinício declarado zera progresso E histórico na mesma
            // transação: sequência de dias não sobrevive a um reset.
            transacao.executar {
                cartaoDao.reiniciarProgresso()
                revisaoDao.apagarTodas()
            }
            // Resíduo legado fora do banco: limpa depois, sem transformar
            // uma limpeza que falhou em "reinício que falhou".
            runCatching { progressoLegado.limpar() }
            Unit
        }
    }

    override fun observarPlano(): Flow<PlanoEstudo> =
        planoDao.observar()
            .map { it?.paraDominio() ?: PlanoEstudo.PADRAO }
            .distinctUntilChanged()
            .flowOn(dispatcherComputacao)

    override suspend fun salvarPlano(plano: PlanoEstudo): Resultado<Unit> =
        executar {
            mutex.withLock { planoDao.salvar(plano.paraEntidade()) }
        }

    // ------------------------------------------------------ cartões da pessoa

    override suspend fun criarCartao(
        frente: String,
        verso: String,
        tema: String,
        explicacao: String,
        dificuldadeBase: Int,
        tags: List<String>
    ): Resultado<Flashcard> = executar {
        validarConteudo(frente, verso, tema, explicacao, dificuldadeBase)
        mutex.withLock {
            val cartao = Flashcard(
                id = proximoId(),
                frente = frente.trim(),
                verso = verso.trim(),
                tema = canonizarTema(tema.trim()),
                explicacao = explicacao.trim(),
                dificuldadeBase = dificuldadeBase,
                tags = canonizarTags(SanitizadorTags.sanitizar(tags)),
                criadoPeloUsuario = true
            )
            cartaoDao.inserir(cartao.paraEntidade())
            cartao
        }
    }

    override suspend fun editarCartao(
        cartao: Flashcard
    ): Resultado<Flashcard> = executar {
        validarConteudo(
            cartao.frente, cartao.verso, cartao.tema, cartao.explicacao,
            cartao.dificuldadeBase
        )
        mutex.withLock {
            val atual = cartaoDao.buscarPorId(cartao.id)?.paraDominio()
                ?: throw ErroEstudo.CartaoNaoEncontrado(cartao.id)
            // Conteúdo vem da edição; progresso e origem vêm do banco.
            val editado = atual.copy(
                frente = cartao.frente.trim(),
                verso = cartao.verso.trim(),
                tema = canonizarTema(cartao.tema.trim()),
                explicacao = cartao.explicacao.trim(),
                dificuldadeBase = cartao.dificuldadeBase,
                tags = canonizarTags(SanitizadorTags.sanitizar(cartao.tags)),
                favorito = cartao.favorito,
                suspenso = cartao.suspenso
            )
            atualizarOuFalhar(editado)
            editado
        }
    }

    override suspend fun excluirCartao(id: Int): Resultado<Unit> = executar {
        mutex.withLock {
            if (cartaoDao.excluirPorId(id) == 0) {
                throw ErroEstudo.CartaoNaoEncontrado(id)
            }
            Unit
        }
    }

    override suspend fun alternarFavorito(
        id: Int
    ): Resultado<Flashcard> = alternar(id) { it.copy(favorito = !it.favorito) }

    override suspend fun alternarSuspenso(
        id: Int
    ): Resultado<Flashcard> = alternar(id) { it.copy(suspenso = !it.suspenso) }

    private suspend fun alternar(
        id: Int,
        transformar: (Flashcard) -> Flashcard
    ): Resultado<Flashcard> = executar {
        mutex.withLock {
            val atual = cartaoDao.buscarPorId(id)?.paraDominio()
                ?: throw ErroEstudo.CartaoNaoEncontrado(id)
            val atualizado = transformar(atual)
            atualizarOuFalhar(atualizado)
            atualizado
        }
    }

    /** Atualizar linha que sumiu entre leitura e escrita é erro, não sucesso. */
    private suspend fun atualizarOuFalhar(cartao: Flashcard) {
        if (cartaoDao.atualizar(cartao.paraEntidade()) == 0) {
            throw ErroEstudo.CartaoNaoEncontrado(cartao.id)
        }
    }

    override fun buscarCartoes(consulta: String): Flow<List<Flashcard>> {
        val analisada = ConsultaBusca.analisar(consulta)
        return observarCartoes()
            .map { cartoes ->
                if (analisada.vazia) {
                    cartoes
                } else {
                    val agora = relogio.agoraMillis()
                    cartoes
                        .mapNotNull { cartao ->
                            PontuadorBusca.pontuarCartao(
                                cartao, cacheBusca.camposDe(cartao),
                                analisada, agora
                            )?.let { pontos -> cartao to pontos }
                        }
                        // Ordenação estável: empate mantém ordem de vencimento.
                        .sortedByDescending { it.second }
                        .map { it.first }
                }
            }
            .distinctUntilChanged()
            // A pontuação roda aqui, não na thread de quem coleta.
            .flowOn(dispatcherComputacao)
    }

    override fun buscarNotas(consulta: String): Flow<List<Nota>> {
        val analisada = ConsultaBusca.analisar(consulta)
        return observarNotas()
            .map { notas ->
                if (analisada.vazia) {
                    notas
                } else {
                    notas
                        .mapNotNull { nota ->
                            PontuadorBusca.pontuarNota(
                                nota, cacheBusca.camposDe(nota), analisada
                            )?.let { pontos -> nota to pontos }
                        }
                        // Empate mantém fixadas/recentes na frente.
                        .sortedByDescending { it.second }
                        .map { it.first }
                }
            }
            .distinctUntilChanged()
            .flowOn(dispatcherComputacao)
    }

    override fun observarRedeConhecimento(): Flow<RedeConhecimento> =
        combine(observarNotas(), observarCartoes()) { notas, cartoes ->
            RedeConhecimentoBuilder.montar(notas, cartoes)
        }
            .distinctUntilChanged()
            .flowOn(dispatcherComputacao)

    override suspend fun buscarSemelhantes(
        texto: String,
        limite: Int
    ): Resultado<List<BuscaSemantica.Semelhante>> = executar {
        val documentos = cartaoDao.listarTodos().map { entidade ->
            val cartao = entidade.paraDominio()
            BuscaSemantica.Documento(
                id = cartao.id,
                texto = listOf(
                    cartao.frente, cartao.verso, cartao.tema,
                    cartao.explicacao, cartao.tags.joinToString(" ")
                ).joinToString(" ")
            )
        }
        withContext(dispatcherComputacao) {
            BuscaSemantica.buscar(documentos, texto, limite)
        }
    }

    // ------------------------------------------------------------------ notas

    override fun observarNotas(): Flow<List<Nota>> =
        notaDao.observarTodas()
            .map { entidades -> entidades.map { it.paraDominio() } }
            .distinctUntilChanged()
            .flowOn(dispatcherComputacao)

    override suspend fun salvarNota(nota: Nota): Resultado<Nota> = executar {
        val titulo = nota.titulo.trim()
        val corpo = nota.corpo.trim()
        if (titulo.isEmpty() && corpo.isEmpty()) {
            throw ErroEstudo.Validacao(
                "A nota está vazia — escreva um título ou um texto."
            )
        }
        if (titulo.length > ImportadorDados.MAXIMO_CARACTERES_TITULO_NOTA) {
            throw ErroEstudo.Validacao("O título da nota está longo demais.")
        }
        if (corpo.length > ImportadorDados.MAXIMO_CARACTERES_CORPO_NOTA) {
            throw ErroEstudo.Validacao("A nota está longa demais.")
        }
        if (nota.tema.trim().length > ImportadorDados.MAXIMO_CARACTERES_TEMA) {
            throw ErroEstudo.Validacao("O tema da nota está longo demais.")
        }
        mutex.withLock {
            val agora = relogio.agoraMillis()
            val tema = nota.tema.trim()
                .takeIf { it.isNotEmpty() }
                ?.let { canonizarTema(it) } ?: ""
            val tags = canonizarTags(SanitizadorTags.sanitizar(nota.tags))
            if (nota.id == 0) {
                val criada = nota.copy(
                    titulo = titulo,
                    corpo = corpo,
                    tema = tema,
                    // Instante futuro não entra: relógio errado de quem
                    // chamou não vira nota "criada amanhã".
                    criadaMillis = nota.criadaMillis
                        .takeIf { it in 1..agora } ?: agora,
                    atualizadaMillis = nota.atualizadaMillis
                        .takeIf { it in 1..agora } ?: agora,
                    tags = tags
                )
                val id = notaDao.inserir(criada.paraEntidade())
                criada.copy(id = id.toInt())
            } else {
                val atual = notaDao.buscarPorId(nota.id)?.paraDominio()
                    ?: throw ErroEstudo.NotaNaoEncontrada(nota.id)
                val editada = atual.copy(
                    titulo = titulo,
                    corpo = corpo,
                    tema = tema,
                    fixada = nota.fixada,
                    atualizadaMillis = agora,
                    tags = tags
                )
                if (notaDao.atualizar(editada.paraEntidade()) == 0) {
                    throw ErroEstudo.NotaNaoEncontrada(nota.id)
                }
                editada
            }
        }
    }

    override suspend fun excluirNota(id: Int): Resultado<Unit> = executar {
        mutex.withLock {
            if (notaDao.excluirPorId(id) == 0) {
                throw ErroEstudo.NotaNaoEncontrada(id)
            }
            Unit
        }
    }

    // ------------------------------------------------- desfazer exclusão

    override suspend fun restaurarCartao(
        cartao: Flashcard
    ): Resultado<Flashcard> = executar {
        validarConteudo(
            cartao.frente, cartao.verso, cartao.tema, cartao.explicacao,
            cartao.dificuldadeBase
        )
        mutex.withLock {
            if (cartaoDao.buscarPorId(cartao.id) != null) {
                throw ErroEstudo.Validacao(
                    "Este cartão já está no baralho — nada foi alterado."
                )
            }
            val restaurado = cartao.copy(
                frente = cartao.frente.trim(),
                verso = cartao.verso.trim(),
                tema = canonizarTema(cartao.tema.trim()),
                explicacao = cartao.explicacao.trim(),
                tags = canonizarTags(SanitizadorTags.sanitizar(cartao.tags))
            )
            cartaoDao.inserir(restaurado.paraEntidade())
            restaurado
        }
    }

    override suspend fun restaurarNota(nota: Nota): Resultado<Nota> =
        executar {
            if (nota.id <= 0) {
                throw ErroEstudo.Validacao(
                    "Só dá para restaurar nota que já existiu."
                )
            }
            if (nota.titulo.isBlank() && nota.corpo.isBlank()) {
                throw ErroEstudo.Validacao(
                    "A nota está vazia — nada para restaurar."
                )
            }
            mutex.withLock {
                if (notaDao.buscarPorId(nota.id) != null) {
                    throw ErroEstudo.Validacao(
                        "Esta nota já está no caderno — nada foi alterado."
                    )
                }
                val restaurada = nota.copy(
                    titulo = nota.titulo.trim(),
                    corpo = nota.corpo.trim(),
                    tema = nota.tema.trim()
                        .takeIf { it.isNotEmpty() }
                        ?.let { canonizarTema(it) } ?: "",
                    tags = canonizarTags(
                        SanitizadorTags.sanitizar(nota.tags)
                    )
                )
                notaDao.inserir(restaurada.paraEntidade())
                restaurada
            }
        }

    // ------------------------------------------------------------- importação

    override suspend fun importarJson(texto: String): Resultado<Int> =
        importarComRelatorio(texto).mapear { it.totalImportado }

    override suspend fun importarComRelatorio(
        texto: String
    ): Resultado<RelatorioImportacao> = executar {
        if (texto.length > TAMANHO_MAXIMO_IMPORTACAO) {
            throw ErroEstudo.Validacao(
                "Arquivo grande demais para importar de uma vez."
            )
        }
        if (texto.isBlank()) {
            throw ErroEstudo.Validacao("Nada para importar: arquivo vazio.")
        }
        // Analisar até ~10M de caracteres é CPU, não IO: fora do
        // dispatcher de IO e, claro, fora da thread principal.
        val dados = withContext(dispatcherComputacao) {
            ImportadorDados.analisar(texto)
        }
        mutex.withLock {
            // Uma transação para o arquivo inteiro: importar pela
            // metade (cartões sim, notas não) nunca acontece.
            transacao.executar {
                var cartoesNovos = 0
                var cartoesDuplicados = 0
                var quaseDuplicados = 0
                var notasNovas = 0
                var notasDuplicadas = 0
                var revisoesNovas = 0
                var verificacoesNovas = 0
                var planoAplicado = false
                var declaracaoPreservada = false

                // Canonização dentro do arquivo também: a primeira
                // grafia de tema/tag vence, inclusive contra o banco.
                val temasPorChave = (
                    cartaoDao.listarTemas() + notaDao.listarTemas()
                    ).associateBy { TextoBusca.normalizar(it) }
                    .toMutableMap()
                fun canonizarTemaImportado(tema: String): String =
                    temasPorChave.getOrPut(TextoBusca.normalizar(tema)) { tema }
                val tagsPorChave = (
                    cartaoDao.listarTagsCodificadas() +
                        notaDao.listarTagsCodificadas()
                    ).flatMap { CodificadorTags.decodificar(it) }
                    .associateBy { TextoBusca.normalizar(it) }
                    .toMutableMap()
                fun canonizarTagsImportadas(tags: List<String>): List<String> =
                    SanitizadorTags.sanitizar(tags).map { tag ->
                        tagsPorChave.getOrPut(TextoBusca.normalizar(tag)) { tag }
                    }

                // Cartões: duplicado exato (frente+verso, sem
                // acento/caixa) é ignorado — reimportar o próprio
                // backup não duplica. Mesma frente com verso diferente
                // entra, mas é contado como quase-duplicado para a
                // pessoa revisar. Projeção leve: id/frente/verso.
                val existentes = cartaoDao.listarIdsFrentesEVersos()
                val idPorChave = existentes.associate {
                    TextoBusca.chaveCartao(it.frente, it.verso) to it.id
                }.toMutableMap()
                val frentesConhecidas = existentes
                    .map { TextoBusca.chaveFrente(it.frente) }
                    .toMutableSet()
                // id no arquivo -> id neste aparelho (histórico remapeia).
                val mapaIds = mutableMapOf<Int, Int>()
                var proximo = proximoId().toLong()
                val novosCartoes = mutableListOf<Flashcard>()
                for (importado in dados.cartoes) {
                    val chave = TextoBusca.chaveCartao(
                        importado.frente, importado.verso
                    )
                    val existenteId = idPorChave[chave]
                    if (existenteId != null) {
                        cartoesDuplicados++
                        if (importado.idOriginal > 0) {
                            mapaIds[importado.idOriginal] = existenteId
                        }
                        continue
                    }
                    if (proximo > Int.MAX_VALUE) {
                        throw ErroEstudo.Validacao(
                            "O baralho chegou ao limite de cartões."
                        )
                    }
                    if (!frentesConhecidas.add(
                            TextoBusca.chaveFrente(importado.frente)
                        )
                    ) {
                        quaseDuplicados++
                    }
                    val novoId = proximo++.toInt()
                    idPorChave[chave] = novoId
                    if (importado.idOriginal > 0) {
                        mapaIds[importado.idOriginal] = novoId
                    }
                    novosCartoes.add(
                        importado.copy(
                            tema = canonizarTemaImportado(importado.tema),
                            tags = canonizarTagsImportadas(importado.tags)
                        ).paraFlashcard(novoId)
                    )
                }
                if (novosCartoes.isNotEmpty()) {
                    cartaoDao.inserirTodos(
                        novosCartoes.map { it.paraEntidade() }
                    )
                    cartoesNovos = novosCartoes.size
                }

                // Notas: mesmo cuidado com duplicadas exatas, em lote.
                val chavesNotas = notaDao.listarTitulosECorpos()
                    .map { TextoBusca.chaveNota(it.titulo, it.corpo) }
                    .toMutableSet()
                val agora = relogio.agoraMillis()
                val novasNotas = mutableListOf<Nota>()
                for (nota in dados.notas) {
                    if (!chavesNotas.add(
                            TextoBusca.chaveNota(nota.titulo, nota.corpo)
                        )
                    ) {
                        notasDuplicadas++
                        continue
                    }
                    novasNotas += nota.copy(
                        id = 0,
                        tema = nota.tema.takeIf { it.isNotEmpty() }
                            ?.let { canonizarTemaImportado(it) } ?: "",
                        tags = canonizarTagsImportadas(nota.tags),
                        criadaMillis = nota.criadaMillis.takeIf { it > 0 }
                            ?: agora,
                        atualizadaMillis = nota.atualizadaMillis
                            .takeIf { it > 0 } ?: agora
                    )
                }
                if (novasNotas.isNotEmpty()) {
                    notaDao.inserirTodas(
                        novasNotas.map { it.paraEntidade() }
                    )
                    notasNovas = novasNotas.size
                }

                // Histórico: eventos remapeados para os ids deste
                // aparelho; evento repetido (mesmo cartão, instante e
                // desempenho) não duplica — reimportar o backup é
                // idempotente também na história.
                if (dados.historico.isNotEmpty()) {
                    val chavesRevisoes = revisaoDao.listarChaves()
                        .map {
                            Triple(it.cartaoId, it.instanteMillis, it.desempenho)
                        }
                        .toMutableSet()
                    val novasRevisoes = mutableListOf<RegistroRevisao>()
                    for (revisao in dados.historico) {
                        val cartaoId = mapaIds[revisao.cartaoIdOriginal]
                            ?: continue
                        val chave = Triple(
                            cartaoId, revisao.instanteMillis,
                            revisao.desempenho.name
                        )
                        if (!chavesRevisoes.add(chave)) continue
                        novasRevisoes += RegistroRevisao(
                            cartaoId = cartaoId,
                            instanteMillis = revisao.instanteMillis,
                            desempenho = revisao.desempenho,
                            confiancaDeclarada = revisao.confiancaDeclarada,
                            tempoRespostaMillis = revisao.tempoRespostaMillis,
                            intervaloAntesDias = revisao.intervaloAntesDias,
                            intervaloDepoisDias = revisao.intervaloDepoisDias,
                            proximaRevisaoMillis =
                                revisao.proximaRevisaoMillis,
                            estadoAnterior = revisao.estadoAnterior
                        )
                    }
                    if (novasRevisoes.isNotEmpty()) {
                        revisaoDao.inserirTodas(
                            novasRevisoes.map { it.paraEntidade() }
                        )
                        revisoesNovas = novasRevisoes.size
                    }
                }

                // Virada: declaração da pessoa nunca é sobrescrita por
                // arquivo; verificações de dias novos entram, as do
                // aparelho vencem em caso de mesmo dia.
                dados.virada?.let { importada ->
                    if (viradaDao.buscarVirada() == null) {
                        viradaDao.salvarVirada(
                            ViradaEntity(
                                declaracao = importada.declaracao,
                                declaradaMillis = importada.declaradaMillis
                            )
                        )
                    } else {
                        declaracaoPreservada = true
                    }
                    if (importada.verificacoes.isNotEmpty()) {
                        verificacoesNovas = viradaDao
                            .inserirVerificacoesSeAusentes(
                                importada.verificacoes.map { it.paraEntidade() }
                            )
                            .count { it != -1L }
                    }
                }

                // Plano só volta de exportação própria (restaurar
                // backup); lista de cartões de outra pessoa não mexe
                // no seu plano.
                if (dados.formatoProprio) {
                    dados.plano?.let {
                        planoDao.salvar(it.paraEntidade())
                        planoAplicado = true
                    }
                }

                RelatorioImportacao(
                    formato = dados.formato,
                    cartoesNovos = cartoesNovos,
                    cartoesDuplicados = cartoesDuplicados,
                    quaseDuplicados = quaseDuplicados,
                    notasNovas = notasNovas,
                    notasDuplicadas = notasDuplicadas,
                    revisoesNovas = revisoesNovas,
                    verificacoesNovas = verificacoesNovas,
                    invalidos = dados.invalidos,
                    planoAplicado = planoAplicado,
                    declaracaoPreservada = declaracaoPreservada,
                    integridadeVerificada = dados.integridadeVerificada
                )
            }
        }
    }

    // -------------------------------------------------------------- histórico

    override fun observarHistorico(
        limite: Int
    ): Flow<List<RegistroRevisao>> =
        revisaoDao.observarRecentes(limite.coerceIn(1, 10_000))
            .map { entidades -> entidades.map { it.paraDominio() } }
            .distinctUntilChanged()
            .flowOn(dispatcherComputacao)

    override suspend fun listarHistorico(
    ): Resultado<List<RegistroRevisao>> = executar {
        revisaoDao.listarTodas().map { it.paraDominio() }
    }

    override fun observarDiasEstudados(): Flow<Set<Long>> =
        revisaoDao.observarDiasEstudados()
            .map { dias -> dias.toSet() }
            .distinctUntilChanged()
            .flowOn(dispatcherComputacao)

    override suspend fun desfazerUltimaResposta(
    ): Resultado<Flashcard> = executar {
        mutex.withLock {
            transacao.executar {
                val evento = revisaoDao.ultimaDesfazivel()?.paraDominio()
                    ?: throw ErroEstudo.Validacao(
                        "Não há resposta recente para desfazer."
                    )
                val anterior = evento.estadoAnterior
                    ?: throw ErroEstudo.Validacao(
                        "Não há resposta recente para desfazer."
                    )
                val atual = cartaoDao.buscarPorId(evento.cartaoId)
                    ?.paraDominio()
                    ?: throw ErroEstudo.Validacao(
                        "O cartão da última resposta não está mais no " +
                            "baralho — nada foi alterado."
                    )
                val restaurado = atual.comProgresso(anterior)
                atualizarOuFalhar(restaurado)
                revisaoDao.excluirPorId(evento.id)
                restaurado
            }
        }
    }

    // ----------------------------------------------------------------- virada

    override fun observarVirada(): Flow<EstadoVirada?> = combine(
        viradaDao.observarVirada(),
        viradaDao.observarVerificacoes()
    ) { virada, verificacoes ->
        virada?.paraDominio(verificacoes)
    }
        .distinctUntilChanged()
        .flowOn(dispatcherComputacao)

    override suspend fun salvarDeclaracaoVirada(
        texto: String,
        agoraMillis: Long
    ): Resultado<EstadoVirada> = executar {
        val declaracao = texto.trim()
        if (declaracao.isEmpty()) {
            throw ErroEstudo.Validacao(
                "Escreva sua declaração para começar a Virada."
            )
        }
        validarInstante(agoraMillis)
        mutex.withLock {
            transacao.executar {
                viradaDao.salvarVirada(
                    ViradaEntity(
                        declaracao = declaracao,
                        declaradaMillis = agoraMillis
                    )
                )
                estadoViradaAtual()
            }
        }
    }

    override suspend fun registrarVerificacaoVirada(
        fato: String,
        agoraMillis: Long
    ): Resultado<EstadoVirada> = executar {
        val fatoLimpo = fato.trim()
        if (fatoLimpo.isEmpty()) {
            throw ErroEstudo.Validacao(
                "Conte o fato de hoje que prova sua declaração."
            )
        }
        validarInstante(agoraMillis)
        mutex.withLock {
            transacao.executar {
                if (viradaDao.buscarVirada() == null) {
                    throw ErroEstudo.Validacao(
                        "Declare sua Virada antes de verificar o dia."
                    )
                }
                viradaDao.salvarVerificacao(
                    VerificacaoVirada(
                        diaEpoch = Math.floorDiv(
                            agoraMillis, Flashcard.DIA_MILLIS
                        ),
                        fato = fatoLimpo,
                        registradaMillis = agoraMillis
                    ).paraEntidade()
                )
                estadoViradaAtual()
            }
        }
    }

    private suspend fun estadoViradaAtual(): EstadoVirada {
        val virada = viradaDao.buscarVirada()
            ?: throw ErroEstudo.Validacao("A Virada ainda não foi declarada.")
        return virada.paraDominio(viradaDao.listarVerificacoes())
    }

    // -------------------------------------------------------------- internos

    /**
     * Id novo acima de tudo que já existe e de todo o baralho padrão:
     * cartão da pessoa nunca colide com cartão padrão presente ou
     * futuro de id menor que o teto atual do padrão.
     */
    private suspend fun proximoId(): Int {
        val maiorNoBanco = cartaoDao.maiorId() ?: 0
        val maiorDoPadrao = baralhoSemente.maxOfOrNull { it.id } ?: 0
        val maior = maxOf(maiorNoBanco, maiorDoPadrao)
        if (maior == Int.MAX_VALUE) {
            throw ErroEstudo.Validacao(
                "O baralho chegou ao limite de cartões."
            )
        }
        return maior + 1
    }

    private fun validarInstante(agoraMillis: Long) {
        if (agoraMillis < 0) {
            throw ErroEstudo.Validacao(
                "O relógio do aparelho parece errado. Confira a data e tente de novo."
            )
        }
    }

    private fun validarConteudo(
        frente: String,
        verso: String,
        tema: String,
        explicacao: String,
        dificuldadeBase: Int
    ) {
        if (frente.isBlank()) {
            throw ErroEstudo.Validacao("A frente do cartão está vazia.")
        }
        if (verso.isBlank()) {
            throw ErroEstudo.Validacao("O verso do cartão está vazio.")
        }
        if (tema.isBlank()) {
            throw ErroEstudo.Validacao("Escolha um tema para o cartão.")
        }
        // Mesmos tetos da importação: cartão é uma ideia, não um
        // capítulo colado — e o arquivo exportado sempre reimporta.
        if (frente.trim().length > ImportadorDados.MAXIMO_CARACTERES_FRENTE) {
            throw ErroEstudo.Validacao(
                "A frente está longa demais para um cartão. Resuma um pouco."
            )
        }
        if (verso.trim().length > ImportadorDados.MAXIMO_CARACTERES_VERSO) {
            throw ErroEstudo.Validacao(
                "O verso está longo demais para um cartão. Resuma um pouco."
            )
        }
        if (tema.trim().length > ImportadorDados.MAXIMO_CARACTERES_TEMA) {
            throw ErroEstudo.Validacao("O tema está longo demais.")
        }
        if (explicacao.trim().length >
            ImportadorDados.MAXIMO_CARACTERES_EXPLICACAO
        ) {
            throw ErroEstudo.Validacao("A explicação está longa demais.")
        }
        if (dificuldadeBase !in 1..5) {
            throw ErroEstudo.Validacao(
                "A dificuldade vai de 1 a 5."
            )
        }
    }

    // -------------------------------------------------------- canonização

    /**
     * Grafia canônica de um tema: se já existe tema igual ignorando
     * acento/caixa (em cartão ou nota), a grafia existente vence —
     * "matematica" não cria uma segunda estrela ao lado de
     * "Matemática". Tema realmente novo entra como foi escrito.
     */
    private suspend fun canonizarTema(tema: String): String {
        val chave = TextoBusca.normalizar(tema)
        val existentes = cartaoDao.listarTemas() + notaDao.listarTemas()
        return existentes.firstOrNull {
            TextoBusca.normalizar(it) == chave
        } ?: tema
    }

    /** Idem para tags: "Revisão" e "revisao" são a mesma etiqueta. */
    private suspend fun canonizarTags(tags: List<String>): List<String> {
        if (tags.isEmpty()) return tags
        val existentes = (
            cartaoDao.listarTagsCodificadas() +
                notaDao.listarTagsCodificadas()
            ).flatMap { CodificadorTags.decodificar(it) }
        if (existentes.isEmpty()) return tags
        val porChave = existentes.associateBy { TextoBusca.normalizar(it) }
        return tags.map { tag ->
            porChave[TextoBusca.normalizar(tag)] ?: tag
        }
    }

    /**
     * Executa no dispatcher de IO traduzindo falhas para o domínio:
     * erro de domínio passa como está; IllegalArgumentException (parser
     * de importação, invariante de modelo) vira validação exibível;
     * o resto é falha de persistência. Cancelamento sempre propaga —
     * quem cancelou não recebe um "erro" disfarçado.
     */
    private suspend fun <T> executar(bloco: suspend () -> T): Resultado<T> =
        try {
            Resultado.Sucesso(withContext(dispatcherIo) { bloco() })
        } catch (e: CancellationException) {
            throw e
        } catch (e: ErroEstudo) {
            Resultado.Falha(e)
        } catch (e: IllegalArgumentException) {
            Resultado.Falha(
                ErroEstudo.Validacao(
                    e.message?.takeIf { it.isNotBlank() } ?: "Dados inválidos."
                )
            )
        } catch (e: Exception) {
            Resultado.Falha(ErroEstudo.Persistencia(e))
        }

    private companion object {
        /** ~10 milhões de caracteres: backup gigante ainda cabe. */
        const val TAMANHO_MAXIMO_IMPORTACAO = 10_000_000
    }
}
