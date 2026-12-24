package com.vetbrainx.estudos.domain.exportacao

import com.vetbrainx.estudos.domain.TextoNormalizado
import com.vetbrainx.estudos.domain.model.Flashcard
import com.vetbrainx.estudos.domain.model.Nota

/**
 * Importação de texto delimitado: CSV (vírgula ou ponto-e-vírgula, o
 * padrão de planilha no Brasil), TSV e a exportação de texto do Anki.
 *
 * É a porta de entrada de quem vem de planilha ou de outro app de
 * cartões — e a volta do nosso próprio CSV exportado (cartões e
 * notas), com todo o progresso. Regras:
 *
 *  - delimitador farejado na primeira linha útil (tab, `;` ou `,`),
 *    respeitando aspas; comentário do Anki (`#separator:tab`,
 *    `#html:true`...) manda quando presente;
 *  - com cabeçalho reconhecido (pt/en, com ou sem acento), cada coluna
 *    vai para o seu campo; sem cabeçalho: frente, verso e — em TSV
 *    (Anki) — tags separadas por espaço na 3ª coluna; em CSV a 3ª
 *    coluna é o tema e a 4ª, tags;
 *  - campos entre aspas seguem o RFC 4180 (vírgula, quebra de linha e
 *    aspas dobradas dentro do campo);
 *  - HTML básico do Anki (`<br>`, `<div>`, `<b>`, entidades) vira texto
 *    limpo; número com vírgula decimal entra quando o delimitador é
 *    `;` ou tab; booleano aceita 1/0, sim/não, true/false;
 *  - a proteção contra injeção de fórmula da nossa exportação
 *    (`'=...`) é desfeita na volta;
 *  - linha inválida (sem frente/verso, campo gigante) é ignorada e
 *    contada, nunca derruba o arquivo inteiro.
 */
internal object ImportadorDelimitado {

    /** Apelidos de cabeçalho -> campo, já normalizados (sem acento/caixa). */
    private val apelidosCartao = mapOf(
        "frente" to "frente", "pergunta" to "frente", "front" to "frente",
        "question" to "frente",
        "verso" to "verso", "resposta" to "verso", "back" to "verso",
        "answer" to "verso",
        "tema" to "tema", "topico" to "tema", "deck" to "tema",
        "category" to "tema", "categoria" to "tema",
        "explicacao" to "explicacao", "explanation" to "explicacao",
        "tags" to "tags", "etiquetas" to "tags", "tag" to "tags",
        "favorito" to "favorito", "suspenso" to "suspenso",
        "criado_pelo_usuario" to "criadoPeloUsuario",
        "dificuldade_base" to "dificuldadeBase",
        "dificuldade" to "dificuldadeBase",
        "intervalo_dias" to "intervaloDias",
        "proxima_revisao_millis" to "proximaRevisaoMillis",
        "acertos" to "acertos", "erros" to "erros",
        "estabilidade_dias" to "estabilidadeDias",
        "dificuldade_adaptada" to "dificuldadeAdaptada",
        "sequencia_acertos" to "sequenciaAcertos",
        "lapsos" to "lapsos",
        "ultima_revisao_millis" to "ultimaRevisaoMillis",
        "tempo_medio_resposta_millis" to "tempoMedioRespostaMillis",
        "confianca_media" to "confiancaMedia",
        "respostas_com_confianca" to "respostasComConfianca",
        "id" to "id"
    )

    private val apelidosNota = mapOf(
        "titulo" to "titulo", "title" to "titulo",
        "corpo" to "corpo", "texto" to "corpo", "body" to "corpo",
        "tema" to "tema", "tags" to "tags", "etiquetas" to "tags",
        "fixada" to "fixada",
        "criada_millis" to "criadaMillis",
        "atualizada_millis" to "atualizadaMillis",
        "id" to "id"
    )

    fun analisar(textoBruto: String): DadosImportados {
        var texto = textoBruto.removePrefix("\uFEFF")
        var delimitadorDeclarado: Char? = null
        var htmlDeclarado = false

        // Comentários do Anki no topo: #separator:tab, #html:true,
        // #columns:... — lidos e removidos antes de analisar.
        val linhas = texto.lines().toMutableList()
        while (linhas.isNotEmpty() && linhas.first().trimStart()
                .startsWith("#")
        ) {
            val comentario = linhas.removeAt(0).trim().lowercase()
            when {
                comentario.startsWith("#separator:") -> {
                    delimitadorDeclarado = when (
                        comentario.removePrefix("#separator:").trim()
                    ) {
                        "tab" -> '\t'
                        "semicolon" -> ';'
                        "comma" -> ','
                        "space" -> ' '
                        else -> null
                    }
                }
                comentario.startsWith("#html:") ->
                    htmlDeclarado =
                        comentario.removePrefix("#html:").trim() == "true"
            }
        }
        texto = linhas.joinToString("\n")
        if (texto.isBlank()) {
            throw IllegalArgumentException(
                "Este arquivo não parece uma exportação de estudos: " +
                    "nenhum cartão ou nota foi encontrado."
            )
        }

        val delimitador = delimitadorDeclarado ?: farejarDelimitador(texto)
        val registros = lerRegistros(texto, delimitador)
            .filter { registro -> registro.any { it.isNotBlank() } }
        if (registros.isEmpty()) {
            throw IllegalArgumentException(
                "Este arquivo não parece uma exportação de estudos: " +
                    "nenhum cartão ou nota foi encontrado."
            )
        }

        val cabecalho = registros.first().map {
            TextoNormalizado.normalizar(it.trim())
                .replace(' ', '_')
        }
        val ehNota = cabecalho.any { it in setOf("titulo", "title") } &&
            cabecalho.any { it in setOf("corpo", "body") }
        val temCabecalho = cabecalho.any {
            it in apelidosCartao || it in apelidosNota
        }

        return if (ehNota && temCabecalho) {
            val (notas, invalidos) = analisarNotas(
                registros.drop(1), cabecalho, delimitador
            )
            DadosImportados(
                cartoes = emptyList(),
                notas = notas,
                virada = null,
                plano = null,
                formatoProprio = false,
                invalidos = invalidos,
                formato = FormatoImportacao.DELIMITADO
            )
        } else {
            val dados = if (temCabecalho) registros.drop(1) else registros
            val (cartoes, invalidos) = analisarCartoes(
                dados,
                if (temCabecalho) cabecalho else null,
                delimitador,
                htmlDeclarado
            )
            if (cartoes.isEmpty() && dados.isNotEmpty() && !temCabecalho &&
                dados.all { it.size < 2 }
            ) {
                throw IllegalArgumentException(
                    "Este arquivo não parece uma exportação de estudos: " +
                        "esperava cartões com frente e verso."
                )
            }
            DadosImportados(
                cartoes = cartoes,
                notas = emptyList(),
                virada = null,
                plano = null,
                formatoProprio = false,
                invalidos = invalidos,
                formato = FormatoImportacao.DELIMITADO
            )
        }
    }

    // -------------------------------------------------------------- cartões

    private fun analisarCartoes(
        registros: List<List<String>>,
        cabecalho: List<String>?,
        delimitador: Char,
        html: Boolean
    ): Pair<List<CartaoImportado>, Int> {
        val campos = cabecalho?.map { apelidosCartao[it] }
        val considerados = registros.take(ImportadorDados.MAXIMO_ITENS)
        val cartoes = considerados.mapNotNull { registro ->
            fun valor(campo: String, indiceSemCabecalho: Int): String? {
                val bruto = if (campos != null) {
                    val indice = campos.indexOf(campo)
                    if (indice < 0) null else registro.getOrNull(indice)
                } else {
                    registro.getOrNull(indiceSemCabecalho)
                }
                return bruto?.let { limparCampo(it, html) }
            }

            val frente = valor("frente", 0)?.trim()
                ?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val verso = valor("verso", 1)?.trim()
                ?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            // Sem cabeçalho: TSV (Anki) guarda tags na 3ª coluna; CSV
            // guarda tema na 3ª e tags na 4ª.
            val temaBruto = if (campos != null) {
                valor("tema", -1)
            } else if (delimitador == '\t') {
                if (registro.size >= 4) valor("tema", 2) else null
            } else {
                valor("tema", 2)
            }
            val tagsBrutas = if (campos != null) {
                valor("tags", -1)
            } else if (delimitador == '\t') {
                registro.getOrNull(if (registro.size >= 4) 3 else 2)
                    ?.let { limparCampo(it, html = false) }
            } else {
                valor("tags", 3)
            }
            val tema = temaBruto?.trim()?.takeIf { it.isNotEmpty() }
                ?: ImportadorDados.TEMA_PADRAO
            val explicacao = valor("explicacao", -1)?.trim() ?: ""
            if (frente.length > ImportadorDados.MAXIMO_CARACTERES_FRENTE ||
                verso.length > ImportadorDados.MAXIMO_CARACTERES_VERSO ||
                explicacao.length >
                ImportadorDados.MAXIMO_CARACTERES_EXPLICACAO ||
                tema.length > ImportadorDados.MAXIMO_CARACTERES_TEMA
            ) return@mapNotNull null

            CartaoImportado(
                frente = frente,
                verso = verso,
                tema = tema,
                explicacao = explicacao,
                dificuldadeBase = inteiro(
                    valor("dificuldadeBase", -1), delimitador
                )?.coerceIn(1, 5) ?: 3,
                tags = analisarTagsTexto(tagsBrutas, delimitador),
                favorito = booleano(valor("favorito", -1)) ?: false,
                suspenso = booleano(valor("suspenso", -1)) ?: false,
                criadoPeloUsuario =
                    booleano(valor("criadoPeloUsuario", -1)) ?: true,
                intervaloDias = inteiro(valor("intervaloDias", -1), delimitador)
                    ?.coerceIn(0, Flashcard.INTERVALO_MAXIMO_DIAS) ?: 0,
                proximaRevisaoMillis =
                    longo(valor("proximaRevisaoMillis", -1), delimitador)
                        ?.coerceAtLeast(0L) ?: 0L,
                acertos = inteiro(valor("acertos", -1), delimitador)
                    ?.coerceIn(0, ImportadorDados.MAXIMO_REVISOES) ?: 0,
                erros = inteiro(valor("erros", -1), delimitador)
                    ?.coerceIn(0, ImportadorDados.MAXIMO_REVISOES) ?: 0,
                estabilidadeDias =
                    decimal(valor("estabilidadeDias", -1), delimitador)
                        ?.coerceIn(0.0, 3650.0) ?: 0.0,
                dificuldadeAdaptada =
                    decimal(valor("dificuldadeAdaptada", -1), delimitador)
                        ?.let { if (it < 0.0) -1.0 else it.coerceIn(0.0, 1.0) }
                        ?: -1.0,
                sequenciaAcertos =
                    inteiro(valor("sequenciaAcertos", -1), delimitador)
                        ?.coerceIn(0, ImportadorDados.MAXIMO_REVISOES) ?: 0,
                lapsos = inteiro(valor("lapsos", -1), delimitador)
                    ?.coerceIn(0, ImportadorDados.MAXIMO_REVISOES) ?: 0,
                ultimaRevisaoMillis =
                    longo(valor("ultimaRevisaoMillis", -1), delimitador)
                        ?.coerceAtLeast(0L) ?: 0L,
                tempoMedioRespostaMillis =
                    longo(valor("tempoMedioRespostaMillis", -1), delimitador)
                        ?.coerceIn(
                            0L, ImportadorDados.MAXIMO_TEMPO_RESPOSTA_MILLIS
                        ) ?: 0L,
                confiancaMedia =
                    decimal(valor("confiancaMedia", -1), delimitador)
                        ?.coerceIn(0.0, 5.0) ?: 0.0,
                respostasComConfianca =
                    inteiro(valor("respostasComConfianca", -1), delimitador)
                        ?.coerceIn(0, ImportadorDados.MAXIMO_REVISOES) ?: 0,
                idOriginal = inteiro(valor("id", -1), delimitador)
                    ?.takeIf { it > 0 } ?: 0
            )
        }
        val excedentes =
            (registros.size - considerados.size).coerceAtLeast(0)
        return cartoes to (considerados.size - cartoes.size + excedentes)
    }

    private fun analisarNotas(
        registros: List<List<String>>,
        cabecalho: List<String>,
        delimitador: Char
    ): Pair<List<Nota>, Int> {
        val campos = cabecalho.map { apelidosNota[it] }
        val considerados = registros.take(ImportadorDados.MAXIMO_ITENS)
        val notas = considerados.mapNotNull { registro ->
            fun valor(campo: String): String? {
                val indice = campos.indexOf(campo)
                return if (indice < 0) null
                else registro.getOrNull(indice)
                    ?.let { limparCampo(it, html = false) }
            }
            val titulo = valor("titulo")?.trim() ?: ""
            val corpo = valor("corpo")?.trim() ?: ""
            if (titulo.isEmpty() && corpo.isEmpty()) return@mapNotNull null
            if (titulo.length > ImportadorDados.MAXIMO_CARACTERES_TITULO_NOTA ||
                corpo.length > ImportadorDados.MAXIMO_CARACTERES_CORPO_NOTA
            ) return@mapNotNull null
            Nota(
                id = 0,
                titulo = titulo,
                corpo = corpo,
                tema = valor("tema")?.trim()
                    ?.take(ImportadorDados.MAXIMO_CARACTERES_TEMA) ?: "",
                fixada = booleano(valor("fixada")) ?: false,
                criadaMillis = longo(valor("criadaMillis"), delimitador)
                    ?.coerceAtLeast(0L) ?: 0L,
                atualizadaMillis =
                    longo(valor("atualizadaMillis"), delimitador)
                        ?.coerceAtLeast(0L) ?: 0L,
                tags = analisarTagsTexto(valor("tags"), delimitador)
            )
        }
        val excedentes =
            (registros.size - considerados.size).coerceAtLeast(0)
        return notas to (considerados.size - notas.size + excedentes)
    }

    // ------------------------------------------------------------ registros

    /**
     * Lê registros delimitados com aspas RFC 4180: campo entre aspas
     * pode conter delimitador, quebra de linha e aspas dobradas.
     * Aspa no meio de campo sem aspas é texto comum (não quebra).
     */
    internal fun lerRegistros(
        texto: String,
        delimitador: Char
    ): List<List<String>> {
        val registros = mutableListOf<List<String>>()
        var registro = mutableListOf<String>()
        val campo = StringBuilder()
        var emAspas = false
        var campoComAspas = false
        var i = 0

        fun fecharCampo() {
            registro += campo.toString()
            campo.setLength(0)
            campoComAspas = false
        }
        fun fecharRegistro() {
            fecharCampo()
            registros += registro
            registro = mutableListOf()
        }

        while (i < texto.length) {
            val c = texto[i]
            when {
                emAspas -> {
                    if (c == '"') {
                        if (i + 1 < texto.length && texto[i + 1] == '"') {
                            campo.append('"')
                            i += 2
                        } else {
                            emAspas = false
                            i++
                        }
                    } else {
                        campo.append(c)
                        i++
                    }
                }
                c == '"' && campo.isEmpty() && !campoComAspas -> {
                    emAspas = true
                    campoComAspas = true
                    i++
                }
                c == delimitador -> {
                    fecharCampo()
                    i++
                }
                c == '\r' -> {
                    if (i + 1 < texto.length && texto[i + 1] == '\n') i++
                    fecharRegistro()
                    i++
                }
                c == '\n' -> {
                    fecharRegistro()
                    i++
                }
                else -> {
                    campo.append(c)
                    i++
                }
            }
        }
        // Último registro sem quebra final.
        if (campo.isNotEmpty() || registro.isNotEmpty() || campoComAspas) {
            fecharRegistro()
        }
        return registros
    }

    /** Delimitador mais provável: o que mais separa a primeira linha útil. */
    private fun farejarDelimitador(texto: String): Char {
        val primeiraLinha = texto.lineSequence()
            .firstOrNull { it.isNotBlank() } ?: return ','
        fun contar(delimitador: Char): Int {
            var total = 0
            var emAspas = false
            for (c in primeiraLinha) {
                when {
                    c == '"' -> emAspas = !emAspas
                    c == delimitador && !emAspas -> total++
                }
            }
            return total
        }
        val candidatos = listOf('\t', ';', ',')
        return candidatos.maxByOrNull { contar(it) }
            ?.takeIf { contar(it) > 0 } ?: ','
    }

    // --------------------------------------------------------------- campos

    /**
     * Limpeza de campo: desfaz a proteção anti-fórmula da nossa
     * exportação e, quando o arquivo declara HTML (Anki) ou o campo
     * traz marcação conhecida, converte para texto limpo.
     */
    internal fun limparCampo(bruto: String, html: Boolean): String {
        var texto = bruto
        if (texto.length >= 2 && texto[0] == '\'' &&
            texto[1] in "=+-@\t\r"
        ) {
            texto = texto.drop(1)
        }
        if (html || contemHtmlConhecido(texto)) {
            texto = limparHtml(texto)
        }
        return texto
    }

    private val htmlConhecido = Regex(
        "(?i)<(br|div|p|b|strong|i|em|u|span|ul|ol|li|table|tr|td|img)\\b[^>]*>"
    )

    private fun contemHtmlConhecido(texto: String): Boolean =
        htmlConhecido.containsMatchIn(texto)

    private fun limparHtml(texto: String): String {
        var limpo = texto
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</(div|p|li|tr)>"), "\n")
            .replace(Regex("(?i)<[^>]+>"), "")
        // Entidades mais comuns; &amp; por último para não decodificar
        // duas vezes ("&amp;lt;" é o texto "&lt;", não "<").
        limpo = limpo
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
        return limpo.lines().joinToString("\n") { it.trim() }.trim()
    }

    private fun analisarTagsTexto(
        bruto: String?,
        delimitador: Char
    ): List<String> {
        if (bruto.isNullOrBlank()) return emptyList()
        // Nosso CSV separa tags com ";"; Anki, com espaço; lista JSON
        // em texto, com vírgula. Aceitar todos sem quebrar tag com
        // espaço quando o separador é ";" ou ",".
        return when {
            ';' in bruto -> bruto.split(';')
            ',' in bruto && delimitador != ',' -> bruto.split(',')
            delimitador == '\t' -> bruto.split(Regex("\\s+"))
            else -> listOf(bruto)
        }.map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun numero(bruto: String?, delimitador: Char): Double? {
        val texto = bruto?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val normalizado = if (delimitador != ',' && ',' in texto &&
            '.' !in texto
        ) {
            texto.replace(',', '.')
        } else {
            texto
        }
        return normalizado.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    private fun inteiro(bruto: String?, delimitador: Char): Int? =
        numero(bruto, delimitador)?.let {
            it.coerceIn(Int.MIN_VALUE.toDouble(), Int.MAX_VALUE.toDouble())
                .toInt()
        }

    private fun longo(bruto: String?, delimitador: Char): Long? =
        numero(bruto, delimitador)?.let {
            it.coerceIn(Long.MIN_VALUE.toDouble(), Long.MAX_VALUE.toDouble())
                .toLong()
        }

    private fun decimal(bruto: String?, delimitador: Char): Double? =
        numero(bruto, delimitador)

    private fun booleano(bruto: String?): Boolean? =
        when (bruto?.trim()?.lowercase()) {
            "true", "sim", "1" -> true
            "false", "nao", "não", "0" -> false
            else -> null
        }
}
