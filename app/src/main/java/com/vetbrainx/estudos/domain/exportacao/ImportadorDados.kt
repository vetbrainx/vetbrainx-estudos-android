package com.vetbrainx.estudos.domain.exportacao

import com.vetbrainx.estudos.domain.Desempenho
import com.vetbrainx.estudos.domain.model.DiaSemana
import com.vetbrainx.estudos.domain.model.EstadoProgresso
import com.vetbrainx.estudos.domain.model.EstadoVirada
import com.vetbrainx.estudos.domain.model.Flashcard
import com.vetbrainx.estudos.domain.model.Nota
import com.vetbrainx.estudos.domain.model.PlanoEstudo
import com.vetbrainx.estudos.domain.model.VerificacaoVirada

/**
 * Cartão vindo de um arquivo importado, ainda sem id novo: quem atribui
 * id é o repositório (id de arquivo nunca manda no banco da pessoa).
 * [idOriginal] é o id que o cartão tinha no arquivo (0 quando o arquivo
 * não declara) — só serve para remapear o histórico de revisões que
 * aponta para ele.
 */
data class CartaoImportado(
    val frente: String,
    val verso: String,
    val tema: String,
    val explicacao: String = "",
    val dificuldadeBase: Int = 3,
    val tags: List<String> = emptyList(),
    val favorito: Boolean = false,
    val suspenso: Boolean = false,
    val criadoPeloUsuario: Boolean = true,
    val intervaloDias: Int = 0,
    val proximaRevisaoMillis: Long = 0L,
    val acertos: Int = 0,
    val erros: Int = 0,
    val estabilidadeDias: Double = 0.0,
    val dificuldadeAdaptada: Double = -1.0,
    val sequenciaAcertos: Int = 0,
    val lapsos: Int = 0,
    val ultimaRevisaoMillis: Long = 0L,
    val tempoMedioRespostaMillis: Long = 0L,
    val confiancaMedia: Double = 0.0,
    val respostasComConfianca: Int = 0,
    val idOriginal: Int = 0
) {
    init {
        // O analisador já prende tudo ao válido; estas invariantes
        // protegem quem construir um CartaoImportado por outro caminho.
        require(frente.isNotBlank() && verso.isNotBlank()) {
            "cartão importado precisa de frente e verso"
        }
        require(tema.isNotBlank()) { "cartão importado precisa de tema" }
        require(dificuldadeBase in 1..5) {
            "dificuldadeBase fora de 1..5: $dificuldadeBase"
        }
        require(intervaloDias in 0..Flashcard.INTERVALO_MAXIMO_DIAS) {
            "intervaloDias fora do válido: $intervaloDias"
        }
        require(
            acertos >= 0 && erros >= 0 && respostasComConfianca >= 0 &&
                sequenciaAcertos >= 0 && lapsos >= 0
        ) { "contadores negativos" }
        require(
            proximaRevisaoMillis >= 0 && ultimaRevisaoMillis >= 0 &&
                tempoMedioRespostaMillis >= 0
        ) { "instantes negativos" }
        require(
            estabilidadeDias.isFinite() && confiancaMedia.isFinite() &&
                dificuldadeAdaptada.isFinite()
        ) { "valores adaptativos não finitos" }
        require(idOriginal >= 0) { "idOriginal negativo: $idOriginal" }
    }

    fun paraFlashcard(id: Int): Flashcard = Flashcard(
        id = id,
        frente = frente,
        verso = verso,
        tema = tema,
        explicacao = explicacao,
        dificuldadeBase = dificuldadeBase,
        intervaloDias = intervaloDias,
        proximaRevisaoMillis = proximaRevisaoMillis,
        acertos = acertos,
        erros = erros,
        estabilidadeDias = estabilidadeDias,
        dificuldadeAdaptada = dificuldadeAdaptada,
        sequenciaAcertos = sequenciaAcertos,
        lapsos = lapsos,
        ultimaRevisaoMillis = ultimaRevisaoMillis,
        tempoMedioRespostaMillis = tempoMedioRespostaMillis,
        confiancaMedia = confiancaMedia,
        respostasComConfianca = respostasComConfianca,
        // Cópia: quem importou não muda o cartão mexendo na lista.
        tags = tags.toList(),
        favorito = favorito,
        suspenso = suspenso,
        criadoPeloUsuario = criadoPeloUsuario
    )
}

/**
 * Evento do histórico vindo de arquivo, apontando para o id que o
 * cartão tinha lá ([cartaoIdOriginal]). O repositório remapeia para o
 * id novo (ou para o cartão já existente, se era duplicado).
 */
data class RevisaoImportada(
    val cartaoIdOriginal: Int,
    val instanteMillis: Long,
    val desempenho: Desempenho,
    val confiancaDeclarada: Int = 0,
    val tempoRespostaMillis: Long = 0L,
    val intervaloAntesDias: Int = 0,
    val intervaloDepoisDias: Int = 0,
    val proximaRevisaoMillis: Long = 0L,
    val estadoAnterior: EstadoProgresso? = null
)

/** Tudo o que um arquivo de importação carrega, já validado e preso ao válido. */
data class DadosImportados(
    val cartoes: List<CartaoImportado>,
    val notas: List<Nota>,
    val virada: EstadoVirada?,
    val plano: PlanoEstudo?,
    /** true quando o arquivo é uma exportação deste app (formato próprio). */
    val formatoProprio: Boolean,
    val historico: List<RevisaoImportada> = emptyList(),
    /** Itens presentes no arquivo que foram ignorados por inválidos. */
    val invalidos: Int = 0,
    /** true quando o checksum do formato v3 estava presente e conferiu. */
    val integridadeVerificada: Boolean = false,
    val formato: FormatoImportacao = if (formatoProprio) {
        FormatoImportacao.PROPRIO
    } else {
        FormatoImportacao.JSON_LISTA
    }
)

/**
 * Análise da importação livre — função pura, sem Android.
 *
 * Aceita, pelo conteúdo (não pela extensão):
 *  1. a exportação deste app: objeto com "cartoes", "notas", "virada",
 *     "plano" e (v3) "historico" + checksum de integridade; versões
 *     1–3 entram, versão futura é recusada com explicação;
 *  2. lista simples JSON de cartões: [{"frente": ..., "verso": ...}],
 *     com apelidos comuns (pergunta/resposta, front/back);
 *  3. texto delimitado (CSV/TSV/Anki) — ver [ImportadorDelimitado].
 *
 * Item inválido (sem frente/verso, tipo errado, campo gigante) é
 * ignorado e CONTADO em [DadosImportados.invalidos], nunca derruba a
 * importação inteira; número absurdo é preso ao intervalo válido.
 * Arquivo próprio com checksum que não confere é recusado inteiro:
 * backup quebrado não entra pela metade fingindo estar inteiro.
 */
object ImportadorDados {

    /** Teto de itens por arquivo: protege memória e paciência. */
    const val MAXIMO_ITENS = 10_000

    /** Tema de cartão importado sem tema declarado. */
    const val TEMA_PADRAO = "Importados"

    /** Teto de revisões por cartão: contador absurdo não transborda somas. */
    const val MAXIMO_REVISOES = 1_000_000

    /** Teto do tempo médio de resposta (1 dia): acima disso é dado quebrado. */
    const val MAXIMO_TEMPO_RESPOSTA_MILLIS = 24L * 60L * 60L * 1000L

    /** Tetos de campo: cartão é uma ideia, não um capítulo colado. */
    const val MAXIMO_CARACTERES_FRENTE = 2_000
    const val MAXIMO_CARACTERES_VERSO = 10_000
    const val MAXIMO_CARACTERES_EXPLICACAO = 20_000
    const val MAXIMO_CARACTERES_TEMA = 120
    const val MAXIMO_CARACTERES_TITULO_NOTA = 500
    const val MAXIMO_CARACTERES_CORPO_NOTA = 100_000

    fun analisar(texto: String): DadosImportados {
        val limpo = texto.trim().removePrefix("\uFEFF").trim()
        // Markdown de nota (frontmatter ou "# título") antes do
        // delimitado: nota não é cartão de duas colunas.
        if (MarkdownNotas.pareceMarkdown(texto)) {
            return MarkdownNotas.importar(texto)
        }
        if (ImportadorCanvas.pareceCanvas(texto)) {
            return ImportadorCanvas.importar(texto)
        }
        // Raiz JSON que não é objeto/lista (texto, número, vazio)
        // não é arquivo de estudos: recusar com explicação, nunca
        // fingir que é CSV de uma coluna.
        if (limpo.isEmpty() || limpo.first() == '"' ||
            limpo.first().isDigit() || limpo == "true" ||
            limpo == "false" || limpo == "null"
        ) {
            throw IllegalArgumentException(
                "Este arquivo não parece uma exportação de estudos: " +
                    "esperava cartões/notas em JSON, CSV, TSV, " +
                    "Markdown ou canvas."
            )
        }
        // Delimitado não começa com { nem [: CSV/TSV/Anki.
        if (!limpo.startsWith("{") && !limpo.startsWith("[")) {
            return ImportadorDelimitado.analisar(texto)
        }
        val raiz = JsonMinimo.analisar(limpo)
        return when (raiz) {
            is JsonValor.Lista -> {
                val (cartoes, invalidos) = analisarCartoes(raiz.itens)
                DadosImportados(
                    cartoes = cartoes,
                    notas = emptyList(),
                    virada = null,
                    plano = null,
                    formatoProprio = false,
                    invalidos = invalidos,
                    formato = FormatoImportacao.JSON_LISTA
                )
            }
            is JsonValor.Objeto -> analisarObjeto(raiz)
            else -> throw IllegalArgumentException(
                "Este arquivo não parece uma exportação de estudos: " +
                    "esperava um objeto ou uma lista de cartões."
            )
        }
    }

    private fun analisarObjeto(raiz: JsonValor.Objeto): DadosImportados {
        val formatoProprio =
            (raiz.campos["formato"] as? JsonValor.Texto)?.valor ==
                "vetbrainx-estudos"
        val versao = inteiro(raiz, "versao")
        if (formatoProprio && versao != null &&
            versao > ExportadorDados.VERSAO_FORMATO
        ) {
            throw IllegalArgumentException(
                "Este arquivo foi exportado por uma versão mais nova do " +
                    "app (formato $versao). Atualize o app para importar " +
                    "sem perder nada."
            )
        }
        val (cartoes, invalidosCartoes) = analisarCartoes(
            (raiz.campos["cartoes"] as? JsonValor.Lista)?.itens ?: emptyList()
        )
        val (notas, invalidosNotas) = analisarNotas(
            (raiz.campos["notas"] as? JsonValor.Lista)?.itens ?: emptyList()
        )
        val (historico, invalidosHistorico) = analisarHistorico(
            (raiz.campos["historico"] as? JsonValor.Lista)?.itens
                ?: emptyList()
        )
        val virada = analisarVirada(raiz.campos)
        val plano = analisarPlano(raiz.campos["plano"])

        val checksum = (raiz.campos["integridade"] as? JsonValor.Texto)
            ?.valor?.trim()?.lowercase()
        var integridadeVerificada = false
        if (formatoProprio && !checksum.isNullOrEmpty()) {
            val calculado = IntegridadeDados.calcular(
                cartoes, notas, virada, plano, historico
            )
            if (calculado != checksum) {
                throw IllegalArgumentException(
                    "Este arquivo de backup parece danificado: a prova " +
                        "de integridade não confere. Nada foi importado " +
                        "para não misturar dado quebrado ao seu baralho."
                )
            }
            integridadeVerificada = true
        }

        return DadosImportados(
            cartoes = cartoes,
            notas = notas,
            virada = virada,
            plano = plano,
            formatoProprio = formatoProprio,
            historico = historico,
            invalidos = invalidosCartoes + invalidosNotas + invalidosHistorico,
            integridadeVerificada = integridadeVerificada,
            formato = if (formatoProprio) {
                FormatoImportacao.PROPRIO
            } else {
                FormatoImportacao.JSON_LISTA
            }
        )
    }

    // -------------------------------------------------------------- cartões

    /** Cartões válidos + quantos itens foram ignorados por inválidos. */
    internal fun analisarCartoes(
        itens: List<JsonValor>
    ): Pair<List<CartaoImportado>, Int> {
        val considerados = itens.take(MAXIMO_ITENS)
        val cartoes = considerados.mapNotNull { item ->
            val obj = item as? JsonValor.Objeto ?: return@mapNotNull null
            val frente = texto(obj, "frente", "pergunta", "front", "question")
                ?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val verso = texto(obj, "verso", "resposta", "back", "answer")
                ?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val explicacao = texto(obj, "explicacao", "explanation")
                ?.trim() ?: ""
            val tema = texto(obj, "tema", "topico", "deck", "category")
                ?.trim()?.takeIf { it.isNotEmpty() } ?: TEMA_PADRAO
            if (frente.length > MAXIMO_CARACTERES_FRENTE ||
                verso.length > MAXIMO_CARACTERES_VERSO ||
                explicacao.length > MAXIMO_CARACTERES_EXPLICACAO ||
                tema.length > MAXIMO_CARACTERES_TEMA
            ) return@mapNotNull null
            CartaoImportado(
                frente = frente,
                verso = verso,
                tema = tema,
                explicacao = explicacao,
                dificuldadeBase = inteiro(obj, "dificuldadeBase", "dificuldade")
                    ?.coerceIn(1, 5) ?: 3,
                tags = analisarTags(obj.campos["tags"]),
                favorito = booleano(obj, "favorito") ?: false,
                suspenso = booleano(obj, "suspenso") ?: false,
                criadoPeloUsuario = booleano(obj, "criadoPeloUsuario") ?: true,
                intervaloDias = inteiro(obj, "intervaloDias")
                    ?.coerceIn(0, Flashcard.INTERVALO_MAXIMO_DIAS) ?: 0,
                proximaRevisaoMillis = longo(obj, "proximaRevisaoMillis")
                    ?.coerceAtLeast(0L) ?: 0L,
                acertos = inteiro(obj, "acertos")
                    ?.coerceIn(0, MAXIMO_REVISOES) ?: 0,
                erros = inteiro(obj, "erros")
                    ?.coerceIn(0, MAXIMO_REVISOES) ?: 0,
                estabilidadeDias = decimal(obj, "estabilidadeDias")
                    ?.coerceIn(0.0, 3650.0) ?: 0.0,
                dificuldadeAdaptada = decimal(obj, "dificuldadeAdaptada")
                    ?.let { if (it < 0.0) -1.0 else it.coerceIn(0.0, 1.0) }
                    ?: -1.0,
                sequenciaAcertos = inteiro(obj, "sequenciaAcertos")
                    ?.coerceIn(0, MAXIMO_REVISOES) ?: 0,
                lapsos = inteiro(obj, "lapsos")
                    ?.coerceIn(0, MAXIMO_REVISOES) ?: 0,
                ultimaRevisaoMillis = longo(obj, "ultimaRevisaoMillis")
                    ?.coerceAtLeast(0L) ?: 0L,
                tempoMedioRespostaMillis = longo(obj, "tempoMedioRespostaMillis")
                    ?.coerceIn(0L, MAXIMO_TEMPO_RESPOSTA_MILLIS) ?: 0L,
                confiancaMedia = decimal(obj, "confiancaMedia")
                    ?.coerceIn(0.0, 5.0) ?: 0.0,
                respostasComConfianca = inteiro(
                    obj, "respostasComConfianca"
                )?.coerceIn(0, MAXIMO_REVISOES) ?: 0,
                idOriginal = inteiro(obj, "id")?.takeIf { it > 0 } ?: 0
            )
        }
        val excedentes = (itens.size - considerados.size).coerceAtLeast(0)
        return cartoes to (considerados.size - cartoes.size + excedentes)
    }

    internal fun analisarTags(valor: JsonValor?): List<String> = when (valor) {
        is JsonValor.Lista -> valor.itens
            .mapNotNull { (it as? JsonValor.Texto)?.valor }
        is JsonValor.Texto -> valor.valor.split(",", ";")
        else -> emptyList()
    }

    // ---------------------------------------------------------------- notas

    private fun analisarNotas(
        itens: List<JsonValor>
    ): Pair<List<Nota>, Int> {
        val considerados = itens.take(MAXIMO_ITENS)
        val notas = considerados.mapNotNull { item ->
            val obj = item as? JsonValor.Objeto ?: return@mapNotNull null
            val titulo = texto(obj, "titulo", "title")?.trim() ?: ""
            val corpo = texto(obj, "corpo", "texto", "body")?.trim() ?: ""
            if (titulo.isEmpty() && corpo.isEmpty()) return@mapNotNull null
            if (titulo.length > MAXIMO_CARACTERES_TITULO_NOTA ||
                corpo.length > MAXIMO_CARACTERES_CORPO_NOTA
            ) return@mapNotNull null
            Nota(
                id = 0,
                titulo = titulo,
                corpo = corpo,
                tema = texto(obj, "tema")?.trim()
                    ?.take(MAXIMO_CARACTERES_TEMA) ?: "",
                fixada = booleano(obj, "fixada") ?: false,
                criadaMillis = longo(obj, "criadaMillis")
                    ?.coerceAtLeast(0L) ?: 0L,
                atualizadaMillis = longo(obj, "atualizadaMillis")
                    ?.coerceAtLeast(0L) ?: 0L,
                tags = analisarTags(obj.campos["tags"])
            )
        }
        val excedentes = (itens.size - considerados.size).coerceAtLeast(0)
        return notas to (considerados.size - notas.size + excedentes)
    }

    // ------------------------------------------------------------ histórico

    private fun analisarHistorico(
        itens: List<JsonValor>
    ): Pair<List<RevisaoImportada>, Int> {
        // Histórico de anos pode passar do teto de cartões: o teto aqui
        // é maior, mas ainda existe (arquivo hostil não vira memória).
        val considerados = itens.take(MAXIMO_ITENS * 10)
        val revisoes = considerados.mapNotNull { item ->
            val obj = item as? JsonValor.Objeto ?: return@mapNotNull null
            val cartaoId = inteiro(obj, "cartaoId")
                ?.takeIf { it > 0 } ?: return@mapNotNull null
            val instante = longo(obj, "instanteMillis")
                ?.takeIf { it >= 0L } ?: return@mapNotNull null
            val desempenho = texto(obj, "desempenho")?.trim()?.uppercase()
                ?.let { nome ->
                    Desempenho.entries.firstOrNull { it.name == nome }
                }
                ?: booleano(obj, "acertou")?.let {
                    if (it) Desempenho.ACERTOU else Desempenho.ERROU
                }
                ?: return@mapNotNull null
            RevisaoImportada(
                cartaoIdOriginal = cartaoId,
                instanteMillis = instante,
                desempenho = desempenho,
                confiancaDeclarada = inteiro(obj, "confiancaDeclarada")
                    ?.coerceIn(0, 5) ?: 0,
                tempoRespostaMillis = longo(obj, "tempoRespostaMillis")
                    ?.coerceIn(0L, MAXIMO_TEMPO_RESPOSTA_MILLIS) ?: 0L,
                intervaloAntesDias = inteiro(obj, "intervaloAntesDias")
                    ?.coerceIn(0, Flashcard.INTERVALO_MAXIMO_DIAS) ?: 0,
                intervaloDepoisDias = inteiro(obj, "intervaloDepoisDias")
                    ?.coerceIn(0, Flashcard.INTERVALO_MAXIMO_DIAS) ?: 0,
                proximaRevisaoMillis = longo(obj, "proximaRevisaoMillis")
                    ?.coerceAtLeast(0L) ?: 0L,
                estadoAnterior = analisarEstadoAnterior(
                    obj.campos["estadoAnterior"] as? JsonValor.Objeto
                )
            )
        }
        val excedentes = (itens.size - considerados.size).coerceAtLeast(0)
        return revisoes to (considerados.size - revisoes.size + excedentes)
    }

    private fun analisarEstadoAnterior(
        obj: JsonValor.Objeto?
    ): EstadoProgresso? {
        if (obj == null) return null
        return EstadoProgresso(
            intervaloDias = inteiro(obj, "intervaloDias")
                ?.coerceIn(0, Flashcard.INTERVALO_MAXIMO_DIAS) ?: 0,
            proximaRevisaoMillis = longo(obj, "proximaRevisaoMillis")
                ?.coerceAtLeast(0L) ?: 0L,
            acertos = inteiro(obj, "acertos")
                ?.coerceIn(0, MAXIMO_REVISOES) ?: 0,
            erros = inteiro(obj, "erros")
                ?.coerceIn(0, MAXIMO_REVISOES) ?: 0,
            estabilidadeDias = decimal(obj, "estabilidadeDias")
                ?.coerceIn(0.0, 3650.0) ?: 0.0,
            dificuldadeAdaptada = decimal(obj, "dificuldadeAdaptada")
                ?.let { if (it < 0.0) -1.0 else it.coerceIn(0.0, 1.0) }
                ?: -1.0,
            sequenciaAcertos = inteiro(obj, "sequenciaAcertos")
                ?.coerceIn(0, MAXIMO_REVISOES) ?: 0,
            lapsos = inteiro(obj, "lapsos")
                ?.coerceIn(0, MAXIMO_REVISOES) ?: 0,
            ultimaRevisaoMillis = longo(obj, "ultimaRevisaoMillis")
                ?.coerceAtLeast(0L) ?: 0L,
            tempoMedioRespostaMillis = longo(obj, "tempoMedioRespostaMillis")
                ?.coerceIn(0L, MAXIMO_TEMPO_RESPOSTA_MILLIS) ?: 0L,
            confiancaMedia = decimal(obj, "confiancaMedia")
                ?.coerceIn(0.0, 5.0) ?: 0.0,
            respostasComConfianca = inteiro(
                obj, "respostasComConfianca"
            )?.coerceIn(0, MAXIMO_REVISOES) ?: 0
        )
    }

    // --------------------------------------------------------------- virada

    private fun analisarVirada(campos: Map<String, JsonValor>): EstadoVirada? {
        val virada = campos["virada"] as? JsonValor.Objeto
        if (virada != null) {
            val declaracao = texto(virada, "declaracao", "frase")
                ?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val verificacoes =
                (virada.campos["verificacoes"] as? JsonValor.Lista)?.itens
                    .orEmpty()
                    .take(MAXIMO_ITENS)
                    .mapNotNull { item ->
                        val obj = item as? JsonValor.Objeto
                            ?: return@mapNotNull null
                        val dia = longo(obj, "diaEpoch")
                            ?.takeIf { it >= 0 } ?: return@mapNotNull null
                        val fato = texto(obj, "fato")?.trim()
                            ?.takeIf { it.isNotEmpty() }
                            ?: return@mapNotNull null
                        VerificacaoVirada(
                            diaEpoch = dia,
                            fato = fato,
                            registradaMillis = longo(obj, "registradaMillis")
                                ?.coerceAtLeast(0L) ?: 0L
                        )
                    }
                    .distinctBy { it.diaEpoch }
                    .sortedBy { it.diaEpoch }
            return EstadoVirada(
                declaracao = declaracao,
                declaradaMillis = longo(virada, "declaradaMillis")
                    ?.coerceAtLeast(0L) ?: 0L,
                verificacoes = verificacoes
            )
        }
        // Formato antigo da exportação legada: decisaoIdentidade.
        val decisao = campos["decisaoIdentidade"] as? JsonValor.Objeto
            ?: return null
        val frase = texto(decisao, "frase")?.trim()
            ?.takeIf { it.isNotEmpty() } ?: return null
        val dias = (decisao.campos["diasVerificados"] as? JsonValor.Lista)
            ?.itens.orEmpty()
            .mapNotNull { (it as? JsonValor.Numero)?.valor?.toLong() }
            .filter { it >= 0 }
            .distinct().sorted()
        return EstadoVirada(
            declaracao = frase,
            declaradaMillis = longo(decisao, "registradaEmMillis")
                ?.coerceAtLeast(0L) ?: 0L,
            verificacoes = dias.map { dia ->
                VerificacaoVirada(
                    diaEpoch = dia,
                    fato = "Dia verificado (importado).",
                    registradaMillis = 0L
                )
            }
        )
    }

    // ---------------------------------------------------------------- plano

    private fun analisarPlano(valor: JsonValor?): PlanoEstudo? {
        val obj = valor as? JsonValor.Objeto ?: return null
        val dias = (obj.campos["diasSemana"] as? JsonValor.Lista)?.itens
            .orEmpty()
            .mapNotNull { item ->
                val nome = (item as? JsonValor.Texto)?.valor ?: return@mapNotNull null
                DiaSemana.entries.firstOrNull { it.name == nome.trim() }
            }
            .toSet()
        return runCatching {
            PlanoEstudo(
                metaDiariaCartoes = inteiro(obj, "metaDiariaCartoes")
                    ?.coerceIn(1, PlanoEstudo.META_MAXIMA)
                    ?: PlanoEstudo.PADRAO.metaDiariaCartoes,
                diasSemana = dias.ifEmpty { DiaSemana.entries.toSet() },
                minutosPorSessao = inteiro(obj, "minutosPorSessao")
                    ?.coerceIn(1, PlanoEstudo.MINUTOS_MAXIMOS)
                    ?: PlanoEstudo.PADRAO.minutosPorSessao
            )
        }.getOrNull()
    }

    // -------------------------------------------------------------- leitura

    internal fun texto(obj: JsonValor.Objeto, vararg chaves: String): String? {
        for (chave in chaves) {
            val valor = obj.campos[chave] as? JsonValor.Texto
            if (valor != null) return valor.valor
        }
        return null
    }

    private fun numero(obj: JsonValor.Objeto, vararg chaves: String): Double? {
        for (chave in chaves) {
            when (val valor = obj.campos[chave]) {
                is JsonValor.Numero -> return valor.valor
                is JsonValor.Texto -> valor.valor.trim().toDoubleOrNull()
                    ?.takeIf { it.isFinite() }
                    ?.let { return it }
                else -> Unit
            }
        }
        return null
    }

    internal fun inteiro(obj: JsonValor.Objeto, vararg chaves: String): Int? =
        numero(obj, *chaves)?.let {
            it.coerceIn(Int.MIN_VALUE.toDouble(), Int.MAX_VALUE.toDouble()).toInt()
        }

    internal fun longo(obj: JsonValor.Objeto, vararg chaves: String): Long? =
        numero(obj, *chaves)?.let {
            it.coerceIn(Long.MIN_VALUE.toDouble(), Long.MAX_VALUE.toDouble()).toLong()
        }

    private fun decimal(obj: JsonValor.Objeto, vararg chaves: String): Double? =
        numero(obj, *chaves)?.takeIf { it.isFinite() }

    internal fun booleano(
        obj: JsonValor.Objeto,
        vararg chaves: String
    ): Boolean? {
        for (chave in chaves) {
            when (val valor = obj.campos[chave]) {
                is JsonValor.Booleano -> return valor.valor
                is JsonValor.Numero -> return valor.valor != 0.0
                is JsonValor.Texto -> when (valor.valor.trim().lowercase()) {
                    "true", "sim", "1" -> return true
                    "false", "nao", "não", "0" -> return false
                    else -> Unit
                }
                else -> Unit
            }
        }
        return null
    }
}
