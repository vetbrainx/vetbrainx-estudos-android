package com.vetbrainx.estudos.domain.exportacao

import com.vetbrainx.estudos.domain.model.EstadoVirada
import com.vetbrainx.estudos.domain.model.Flashcard
import com.vetbrainx.estudos.domain.model.Nota
import com.vetbrainx.estudos.domain.model.PlanoEstudo
import com.vetbrainx.estudos.domain.model.RegistroRevisao

enum class FormatoExportacao(val extensao: String, val tipoMime: String) {
    JSON("json", "application/json"),
    CSV("csv", "text/csv"),

    /** Notas em Markdown com propriedades: o caderno em texto aberto. */
    MARKDOWN("md", "text/markdown")
}

/**
 * Exportação livre dos dados — posse vitalícia na prática: tudo o que
 * a pessoa estudou sai em formato aberto (JSON versionado ou CSV),
 * sem conta, sem pedir permissão, legível por qualquer ferramenta e
 * importável de volta (ver [ImportadorDados]).
 *
 * Geradores puros (sem Android, sem biblioteca de serialização):
 * a escrita/compartilhamento do arquivo é responsabilidade da UI
 * (Storage Access Framework / folha de compartilhamento).
 */
object ExportadorDados {

    /**
     * Versão do formato JSON. v2 acrescenta tags/favorito/suspenso/
     * origem no cartão, notas e virada. v3 acrescenta o histórico de
     * revisões, tags nas notas, contagens e o checksum de integridade
     * (ver [IntegridadeDados]). A importação aceita v1–v3; leitor
     * antigo ignora o que não conhece.
     */
    const val VERSAO_FORMATO = 3

    /** Pré-alocação máxima do buffer de exportação (~16M caracteres). */
    private const val CAPACIDADE_MAXIMA = 16L * 1024L * 1024L

    fun exportar(
        cartoes: List<Flashcard>,
        plano: PlanoEstudo,
        formato: FormatoExportacao,
        exportadoEmMillis: Long,
        notas: List<Nota> = emptyList(),
        virada: EstadoVirada? = null,
        historico: List<RegistroRevisao> = emptyList()
    ): String = when (formato) {
        FormatoExportacao.JSON -> paraJson(
            cartoes, plano, exportadoEmMillis, notas, virada, historico
        )
        FormatoExportacao.CSV -> paraCsv(cartoes)
        FormatoExportacao.MARKDOWN -> MarkdownNotas.exportar(notas)
    }

    /**
     * Nome legível e único: data (UTC) para a pessoa reconhecer o
     * arquivo anos depois + instante para duas exportações no mesmo
     * dia nunca colidirem.
     */
    fun nomeArquivo(formato: FormatoExportacao, exportadoEmMillis: Long): String {
        require(exportadoEmMillis >= 0) {
            "exportadoEmMillis não pode ser negativo: $exportadoEmMillis"
        }
        val (ano, mes, dia) = dataCivil(
            Math.floorDiv(exportadoEmMillis, Flashcard.DIA_MILLIS)
        )
        val data = "%04d%02d%02d".format(ano, mes, dia)
        return "vetbrainx-estudos-$data-$exportadoEmMillis.${formato.extensao}"
    }

    /** Dias desde 1970-01-01 -> (ano, mês, dia) civil, aritmética pura. */
    private fun dataCivil(diasEpoch: Long): Triple<Long, Long, Long> {
        // Algoritmo civil de Howard Hinnant, domínio público.
        val z = diasEpoch + 719_468L
        val era = Math.floorDiv(z, 146_097L)
        val diaDaEra = z - era * 146_097L
        val anoDaEra = (diaDaEra - diaDaEra / 1_460L + diaDaEra / 36_524L -
            diaDaEra / 146_096L) / 365L
        val ano = anoDaEra + era * 400L
        val diaDoAno = diaDaEra -
            (365L * anoDaEra + anoDaEra / 4L - anoDaEra / 100L)
        val mesPrimario = (5L * diaDoAno + 2L) / 153L
        val dia = diaDoAno - (153L * mesPrimario + 2L) / 5L + 1L
        val mes = if (mesPrimario < 10L) mesPrimario + 3L else mesPrimario - 9L
        return Triple(if (mes <= 2L) ano + 1L else ano, mes, dia)
    }

    fun paraJson(
        cartoes: List<Flashcard>,
        plano: PlanoEstudo,
        exportadoEmMillis: Long,
        notas: List<Nota> = emptyList(),
        virada: EstadoVirada? = null,
        historico: List<RegistroRevisao> = emptyList()
    ): String {
        require(exportadoEmMillis >= 0) {
            "exportadoEmMillis não pode ser negativo: $exportadoEmMillis"
        }
        // Capacidade estimada: baralho grande não realoca o buffer
        // dezenas de vezes crescendo de 16 em 16 caracteres.
        val sb = StringBuilder(
            (1024L + cartoes.size * 320L + notas.size * 160L)
                .coerceAtMost(CAPACIDADE_MAXIMA).toInt()
        )
        sb.append("{\n")
        sb.append("  \"formato\": \"vetbrainx-estudos\",\n")
        sb.append("  \"versao\": $VERSAO_FORMATO,\n")
        sb.append("  \"exportadoEmMillis\": $exportadoEmMillis,\n")
        sb.append("  \"posse\": \"dados da pessoa que estuda; exportação livre\",\n")
        sb.append("  \"contagens\": {\"cartoes\": ${cartoes.size}, ")
        sb.append("\"notas\": ${notas.size}, ")
        sb.append("\"revisoes\": ${historico.size}, ")
        sb.append("\"verificacoesVirada\": ${virada?.verificacoes?.size ?: 0}},\n")
        sb.append("  \"integridade\": \"")
        sb.append(
            IntegridadeDados.calcular(
                cartoes.map { it.comoImportado() },
                notas,
                virada,
                plano,
                historico.map { it.comoImportada() }
            )
        )
        sb.append("\",\n")
        sb.append("  \"plano\": {\n")
        sb.append("    \"metaDiariaCartoes\": ${plano.metaDiariaCartoes},\n")
        sb.append("    \"minutosPorSessao\": ${plano.minutosPorSessao},\n")
        sb.append("    \"diasSemana\": [")
        sb.append(plano.diasSemana.sortedBy { it.ordinal }
            .joinToString(", ") { "\"${it.name}\"" })
        sb.append("]\n  },\n")
        sb.append("  \"virada\": ")
        if (virada == null) {
            sb.append("null,\n")
        } else {
            sb.append("{\n")
            sb.append("    \"declaracao\": ${jsonTexto(virada.declaracao)},\n")
            sb.append("    \"declaradaMillis\": ${virada.declaradaMillis},\n")
            sb.append("    \"verificacoes\": [")
            if (virada.verificacoes.isNotEmpty()) sb.append("\n")
            virada.verificacoes.forEachIndexed { indice, v ->
                sb.append("      {\"diaEpoch\": ${v.diaEpoch}, ")
                sb.append("\"fato\": ${jsonTexto(v.fato)}, ")
                sb.append("\"registradaMillis\": ${v.registradaMillis}}")
                if (indice < virada.verificacoes.lastIndex) sb.append(",")
                sb.append("\n")
            }
            if (virada.verificacoes.isNotEmpty()) sb.append("    ")
            sb.append("]\n  },\n")
        }
        sb.append("  \"notas\": [")
        if (notas.isNotEmpty()) sb.append("\n")
        notas.forEachIndexed { indice, n ->
            sb.append("    {")
            sb.append("\"id\": ${n.id}, ")
            sb.append("\"titulo\": ${jsonTexto(n.titulo)}, ")
            sb.append("\"corpo\": ${jsonTexto(n.corpo)}, ")
            sb.append("\"tema\": ${jsonTexto(n.tema)}, ")
            sb.append("\"tags\": [")
            sb.append(n.tags.joinToString(", ") { jsonTexto(it) })
            sb.append("], ")
            sb.append("\"fixada\": ${n.fixada}, ")
            sb.append("\"criadaMillis\": ${n.criadaMillis}, ")
            sb.append("\"atualizadaMillis\": ${n.atualizadaMillis}")
            sb.append("}")
            if (indice < notas.lastIndex) sb.append(",")
            sb.append("\n")
        }
        if (notas.isNotEmpty()) sb.append("  ")
        sb.append("],\n")
        sb.append("  \"historico\": [")
        if (historico.isNotEmpty()) sb.append("\n")
        historico.forEachIndexed { indice, r ->
            sb.append("    {")
            sb.append("\"cartaoId\": ${r.cartaoId}, ")
            sb.append("\"instanteMillis\": ${r.instanteMillis}, ")
            sb.append("\"desempenho\": \"${r.desempenho.name}\", ")
            sb.append("\"confiancaDeclarada\": ${r.confiancaDeclarada}, ")
            sb.append("\"tempoRespostaMillis\": ${r.tempoRespostaMillis}, ")
            sb.append("\"intervaloAntesDias\": ${r.intervaloAntesDias}, ")
            sb.append("\"intervaloDepoisDias\": ${r.intervaloDepoisDias}, ")
            sb.append("\"proximaRevisaoMillis\": ${r.proximaRevisaoMillis}, ")
            sb.append("\"estadoAnterior\": ")
            val anterior = r.estadoAnterior
            if (anterior == null) {
                sb.append("null")
            } else {
                sb.append("{")
                sb.append("\"intervaloDias\": ${anterior.intervaloDias}, ")
                sb.append(
                    "\"proximaRevisaoMillis\": ${anterior.proximaRevisaoMillis}, "
                )
                sb.append("\"acertos\": ${anterior.acertos}, ")
                sb.append("\"erros\": ${anterior.erros}, ")
                sb.append(
                    "\"estabilidadeDias\": ${numeroJson(anterior.estabilidadeDias)}, "
                )
                sb.append(
                    "\"dificuldadeAdaptada\": " +
                        "${numeroJson(anterior.dificuldadeAdaptada)}, "
                )
                sb.append(
                    "\"sequenciaAcertos\": ${anterior.sequenciaAcertos}, "
                )
                sb.append("\"lapsos\": ${anterior.lapsos}, ")
                sb.append(
                    "\"ultimaRevisaoMillis\": ${anterior.ultimaRevisaoMillis}, "
                )
                sb.append(
                    "\"tempoMedioRespostaMillis\": " +
                        "${anterior.tempoMedioRespostaMillis}, "
                )
                sb.append(
                    "\"confiancaMedia\": ${numeroJson(anterior.confiancaMedia)}, "
                )
                sb.append(
                    "\"respostasComConfianca\": " +
                        "${anterior.respostasComConfianca}"
                )
                sb.append("}")
            }
            sb.append("}")
            if (indice < historico.lastIndex) sb.append(",")
            sb.append("\n")
        }
        if (historico.isNotEmpty()) sb.append("  ")
        sb.append("],\n")
        sb.append("  \"cartoes\": [")
        if (cartoes.isNotEmpty()) sb.append("\n")
        cartoes.forEachIndexed { indice, c ->
            sb.append("    {")
            sb.append("\"id\": ${c.id}, ")
            sb.append("\"frente\": ${jsonTexto(c.frente)}, ")
            sb.append("\"verso\": ${jsonTexto(c.verso)}, ")
            sb.append("\"tema\": ${jsonTexto(c.tema)}, ")
            sb.append("\"explicacao\": ${jsonTexto(c.explicacao)}, ")
            sb.append("\"dificuldadeBase\": ${c.dificuldadeBase}, ")
            sb.append("\"tags\": [")
            sb.append(c.tags.joinToString(", ") { jsonTexto(it) })
            sb.append("], ")
            sb.append("\"favorito\": ${c.favorito}, ")
            sb.append("\"suspenso\": ${c.suspenso}, ")
            sb.append("\"criadoPeloUsuario\": ${c.criadoPeloUsuario}, ")
            sb.append("\"intervaloDias\": ${c.intervaloDias}, ")
            sb.append("\"proximaRevisaoMillis\": ${c.proximaRevisaoMillis}, ")
            sb.append("\"acertos\": ${c.acertos}, ")
            sb.append("\"erros\": ${c.erros}, ")
            sb.append("\"estabilidadeDias\": ${numeroJson(c.estabilidadeDias)}, ")
            sb.append("\"dificuldadeAdaptada\": ${numeroJson(c.dificuldadeAdaptada)}, ")
            sb.append("\"sequenciaAcertos\": ${c.sequenciaAcertos}, ")
            sb.append("\"lapsos\": ${c.lapsos}, ")
            sb.append("\"ultimaRevisaoMillis\": ${c.ultimaRevisaoMillis}, ")
            sb.append("\"tempoMedioRespostaMillis\": ${c.tempoMedioRespostaMillis}, ")
            sb.append("\"confiancaMedia\": ${numeroJson(c.confiancaMedia)}, ")
            sb.append("\"respostasComConfianca\": ${c.respostasComConfianca}")
            sb.append("}")
            if (indice < cartoes.lastIndex) sb.append(",")
            sb.append("\n")
        }
        if (cartoes.isNotEmpty()) sb.append("  ")
        sb.append("]\n}\n")
        return sb.toString()
    }

    /**
     * CSV RFC 4180 dos cartões: campos com vírgula/aspas/quebra vão
     * entre aspas. Tags separadas por ";", booleanos como 1/0 — abre
     * limpo em planilha e em outros apps de cartões.
     */
    fun paraCsv(cartoes: List<Flashcard>): String {
        val sb = StringBuilder(
            (256L + cartoes.size * 192L).coerceAtMost(CAPACIDADE_MAXIMA).toInt()
        )
        sb.append("id,frente,verso,tema,explicacao,dificuldade_base,tags," +
            "favorito,suspenso,criado_pelo_usuario,intervalo_dias," +
            "proxima_revisao_millis,acertos,erros,estabilidade_dias," +
            "dificuldade_adaptada,sequencia_acertos,lapsos,ultima_revisao_millis," +
            "tempo_medio_resposta_millis,confianca_media,respostas_com_confianca\n")
        for (c in cartoes) {
            sb.append(c.id).append(',')
            sb.append(csvCampo(c.frente)).append(',')
            sb.append(csvCampo(c.verso)).append(',')
            sb.append(csvCampo(c.tema)).append(',')
            sb.append(csvCampo(c.explicacao)).append(',')
            sb.append(c.dificuldadeBase).append(',')
            sb.append(csvCampo(c.tags.joinToString(";"))).append(',')
            sb.append(if (c.favorito) 1 else 0).append(',')
            sb.append(if (c.suspenso) 1 else 0).append(',')
            sb.append(if (c.criadoPeloUsuario) 1 else 0).append(',')
            sb.append(c.intervaloDias).append(',')
            sb.append(c.proximaRevisaoMillis).append(',')
            sb.append(c.acertos).append(',')
            sb.append(c.erros).append(',')
            sb.append(numeroJson(c.estabilidadeDias)).append(',')
            sb.append(numeroJson(c.dificuldadeAdaptada)).append(',')
            sb.append(c.sequenciaAcertos).append(',')
            sb.append(c.lapsos).append(',')
            sb.append(c.ultimaRevisaoMillis).append(',')
            sb.append(c.tempoMedioRespostaMillis).append(',')
            sb.append(numeroJson(c.confiancaMedia)).append(',')
            sb.append(c.respostasComConfianca).append('\n')
        }
        return sb.toString()
    }

    /** CSV das notas, mesmo padrão RFC 4180. */
    fun paraCsvNotas(notas: List<Nota>): String {
        val sb = StringBuilder(
            (128L + notas.size * 128L).coerceAtMost(CAPACIDADE_MAXIMA).toInt()
        )
        sb.append(
            "id,titulo,corpo,tema,tags,fixada,criada_millis,atualizada_millis\n"
        )
        for (n in notas) {
            sb.append(n.id).append(',')
            sb.append(csvCampo(n.titulo)).append(',')
            sb.append(csvCampo(n.corpo)).append(',')
            sb.append(csvCampo(n.tema)).append(',')
            sb.append(csvCampo(n.tags.joinToString(";"))).append(',')
            sb.append(if (n.fixada) 1 else 0).append(',')
            sb.append(n.criadaMillis).append(',')
            sb.append(n.atualizadaMillis).append('\n')
        }
        return sb.toString()
    }

    /** Double não finito viraria JSON inválido; exporta 0.0 no lugar. */
    private fun numeroJson(valor: Double): Double =
        if (valor.isFinite()) valor else 0.0

    private fun jsonTexto(texto: String): String {
        val sb = StringBuilder("\"")
        for (ch in texto) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (ch < ' ') {
                    sb.append("\\u%04x".format(ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        return sb.append('"').toString()
    }

    /**
     * Campo CSV RFC 4180 com proteção contra injeção de fórmula:
     * texto começando com =, +, - ou @ viraria fórmula ao abrir em
     * planilha; o apóstrofo inicial neutraliza e a nossa importação
     * o desfaz na volta (ver ImportadorDelimitado.limparCampo).
     */
    private fun csvCampo(texto: String): String {
        val protegido = if (texto.isNotEmpty() && texto[0] in "=+-@\t\r") {
            "'$texto"
        } else {
            texto
        }
        return if (protegido.any {
                it == ',' || it == '"' || it == '\n' || it == '\r'
            }
        ) {
            "\"" + protegido.replace("\"", "\"\"") + "\""
        } else {
            protegido
        }
    }

    /** O cartão na forma que a importação o relê (base do checksum). */
    private fun Flashcard.comoImportado(): CartaoImportado = CartaoImportado(
        frente = frente,
        verso = verso,
        tema = tema,
        explicacao = explicacao,
        dificuldadeBase = dificuldadeBase,
        tags = tags,
        favorito = favorito,
        suspenso = suspenso,
        criadoPeloUsuario = criadoPeloUsuario,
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
        idOriginal = id
    )

    /** O evento na forma que a importação o relê (base do checksum). */
    private fun RegistroRevisao.comoImportada(): RevisaoImportada =
        RevisaoImportada(
            cartaoIdOriginal = cartaoId,
            instanteMillis = instanteMillis,
            desempenho = desempenho,
            confiancaDeclarada = confiancaDeclarada,
            tempoRespostaMillis = tempoRespostaMillis,
            intervaloAntesDias = intervaloAntesDias,
            intervaloDepoisDias = intervaloDepoisDias,
            proximaRevisaoMillis = proximaRevisaoMillis,
            estadoAnterior = estadoAnterior
        )
}
