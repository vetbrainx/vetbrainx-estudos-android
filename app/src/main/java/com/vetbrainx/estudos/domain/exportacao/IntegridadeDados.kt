package com.vetbrainx.estudos.domain.exportacao

import com.vetbrainx.estudos.domain.model.EstadoVirada
import com.vetbrainx.estudos.domain.model.Nota
import com.vetbrainx.estudos.domain.model.PlanoEstudo
import java.security.MessageDigest

/**
 * Integridade do backup (formato v3): SHA-256 sobre uma forma canônica
 * dos dados exportados.
 *
 * Por que forma canônica e não o texto do arquivo: o checksum precisa
 * conferir depois de o arquivo ser lido e interpretado — espaços,
 * ordem de chaves e ids (que a importação remapeia) não podem quebrar
 * a prova, mas qualquer conteúdo alterado, truncado ou trocado tem de
 * quebrar. A forma canônica prende cada valor ao mesmo intervalo que a
 * importação prende (contadores, intervalos, decimais), apara textos
 * como a importação apara e prefixa cada campo com o comprimento —
 * assim "ab"+"c" e "a"+"bc" nunca colidem, e o backup legítimo sempre
 * confere consigo mesmo.
 *
 * Não é assinatura nem segredo: é prova de integridade contra arquivo
 * quebrado, não contra falsificação deliberada. Posse vitalícia pede
 * saber que o arquivo guardado por anos continua inteiro.
 */
internal object IntegridadeDados {

    fun calcular(
        cartoes: List<CartaoImportado>,
        notas: List<Nota>,
        virada: EstadoVirada?,
        plano: PlanoEstudo?,
        historico: List<RevisaoImportada>
    ): String {
        val sb = StringBuilder()
        sb.append("vetbrainx-estudos-integridade-v3\n")

        sb.append("plano:")
        if (plano == null) {
            sb.append("ausente\n")
        } else {
            campo(sb, plano.metaDiariaCartoes.coerceIn(1, PlanoEstudo.META_MAXIMA))
            campo(sb, plano.minutosPorSessao.coerceIn(1, PlanoEstudo.MINUTOS_MAXIMOS))
            campo(
                sb,
                plano.diasSemana.sortedBy { it.ordinal }
                    .joinToString(",") { it.name }
            )
            sb.append('\n')
        }

        sb.append("virada:")
        if (virada == null) {
            sb.append("ausente\n")
        } else {
            campo(sb, virada.declaracao.trim())
            campo(sb, virada.declaradaMillis.coerceAtLeast(0L))
            val verificacoes = virada.verificacoes
                .filter { it.diaEpoch >= 0 && it.fato.isNotBlank() }
                .distinctBy { it.diaEpoch }
                .sortedBy { it.diaEpoch }
            campo(sb, verificacoes.size)
            for (v in verificacoes) {
                campo(sb, v.diaEpoch)
                campo(sb, v.fato.trim())
                campo(sb, v.registradaMillis.coerceAtLeast(0L))
            }
            sb.append('\n')
        }

        sb.append("notas:").append(notas.size).append('\n')
        for (nota in notas) {
            campo(sb, nota.titulo.trim())
            campo(sb, nota.corpo.trim())
            campo(sb, nota.tema.trim())
            campo(sb, if (nota.fixada) 1 else 0)
            campo(sb, nota.criadaMillis.coerceAtLeast(0L))
            campo(sb, nota.atualizadaMillis.coerceAtLeast(0L))
            campo(sb, nota.tags.size)
            for (tag in nota.tags) campo(sb, tag)
            sb.append('\n')
        }

        sb.append("cartoes:").append(cartoes.size).append('\n')
        for (cartao in cartoes) {
            campo(sb, cartao.frente.trim())
            campo(sb, cartao.verso.trim())
            campo(sb, cartao.tema.trim())
            campo(sb, cartao.explicacao.trim())
            campo(sb, cartao.dificuldadeBase.coerceIn(1, 5))
            campo(sb, cartao.tags.size)
            for (tag in cartao.tags) campo(sb, tag)
            campo(sb, if (cartao.favorito) 1 else 0)
            campo(sb, if (cartao.suspenso) 1 else 0)
            campo(sb, if (cartao.criadoPeloUsuario) 1 else 0)
            campo(sb, cartao.intervaloDias.coerceIn(0, 365))
            campo(sb, cartao.proximaRevisaoMillis.coerceAtLeast(0L))
            campo(sb, cartao.acertos.coerceIn(0, ImportadorDados.MAXIMO_REVISOES))
            campo(sb, cartao.erros.coerceIn(0, ImportadorDados.MAXIMO_REVISOES))
            campo(sb, decimalCanonico(cartao.estabilidadeDias, 0.0, 3650.0))
            campo(sb, dificuldadeCanonica(cartao.dificuldadeAdaptada))
            campo(
                sb,
                cartao.sequenciaAcertos.coerceIn(0, ImportadorDados.MAXIMO_REVISOES)
            )
            campo(sb, cartao.lapsos.coerceIn(0, ImportadorDados.MAXIMO_REVISOES))
            campo(sb, cartao.ultimaRevisaoMillis.coerceAtLeast(0L))
            campo(
                sb,
                cartao.tempoMedioRespostaMillis
                    .coerceIn(0L, ImportadorDados.MAXIMO_TEMPO_RESPOSTA_MILLIS)
            )
            campo(sb, decimalCanonico(cartao.confiancaMedia, 0.0, 5.0))
            campo(
                sb,
                cartao.respostasComConfianca
                    .coerceIn(0, ImportadorDados.MAXIMO_REVISOES)
            )
            sb.append('\n')
        }

        sb.append("historico:").append(historico.size).append('\n')
        for (revisao in historico) {
            campo(sb, revisao.cartaoIdOriginal)
            campo(sb, revisao.instanteMillis.coerceAtLeast(0L))
            campo(sb, revisao.desempenho.name)
            campo(sb, revisao.confiancaDeclarada.coerceIn(0, 5))
            campo(
                sb,
                revisao.tempoRespostaMillis
                    .coerceIn(0L, ImportadorDados.MAXIMO_TEMPO_RESPOSTA_MILLIS)
            )
            campo(sb, revisao.intervaloAntesDias.coerceIn(0, 365))
            campo(sb, revisao.intervaloDepoisDias.coerceIn(0, 365))
            campo(sb, revisao.proximaRevisaoMillis.coerceAtLeast(0L))
            val anterior = revisao.estadoAnterior
            if (anterior == null) {
                campo(sb, "sem-anterior")
            } else {
                campo(sb, anterior.intervaloDias.coerceIn(0, 365))
                campo(sb, anterior.proximaRevisaoMillis.coerceAtLeast(0L))
                campo(sb, anterior.acertos.coerceIn(0, ImportadorDados.MAXIMO_REVISOES))
                campo(sb, anterior.erros.coerceIn(0, ImportadorDados.MAXIMO_REVISOES))
                campo(sb, decimalCanonico(anterior.estabilidadeDias, 0.0, 3650.0))
                campo(sb, dificuldadeCanonica(anterior.dificuldadeAdaptada))
                campo(
                    sb,
                    anterior.sequenciaAcertos
                        .coerceIn(0, ImportadorDados.MAXIMO_REVISOES)
                )
                campo(sb, anterior.lapsos.coerceIn(0, ImportadorDados.MAXIMO_REVISOES))
                campo(sb, anterior.ultimaRevisaoMillis.coerceAtLeast(0L))
                campo(
                    sb,
                    anterior.tempoMedioRespostaMillis
                        .coerceIn(0L, ImportadorDados.MAXIMO_TEMPO_RESPOSTA_MILLIS)
                )
                campo(sb, decimalCanonico(anterior.confiancaMedia, 0.0, 5.0))
            }
            sb.append('\n')
        }

        val resumo = MessageDigest.getInstance("SHA-256")
            .digest(sb.toString().toByteArray(Charsets.UTF_8))
        return resumo.joinToString("") { "%02x".format(it) }
    }

    /** Campo com comprimento: fronteira inequívoca entre valores. */
    private fun campo(sb: StringBuilder, valor: Any) {
        val texto = valor.toString()
        sb.append(texto.length).append(':').append(texto).append(';')
    }

    private fun decimalCanonico(valor: Double, minimo: Double, maximo: Double): String =
        (if (valor.isFinite()) valor.coerceIn(minimo, maximo) else minimo)
            .toString()

    private fun dificuldadeCanonica(valor: Double): String = when {
        !valor.isFinite() || valor < 0.0 -> "-1.0"
        else -> valor.coerceIn(0.0, 1.0).toString()
    }
}
