package com.vetbrainx.estudos.domain.model

/** Resumo de um tema — alimenta as Constelações (brilho = acertos). */
data class TemaResumo(
    val tema: String,
    val total: Int,
    val dominados: Int,
    val vencidos: Int,
    val acertos: Int,
    val erros: Int
)

/**
 * Fotografia do progresso num instante. Função pura: mesmo baralho +
 * mesmo relógio = mesmo resumo. É o que as telas Início/Progresso leem,
 * sem cada tela recalcular do seu jeito.
 */
data class ResumoEstudo(
    val total: Int,
    val vencidos: Int,
    val novos: Int,
    val emAprendizado: Int,
    val dominados: Int,
    val totalAcertos: Int,
    val totalErros: Int,
    /** 0.0..1.0; 0.0 quando ainda não houve resposta. */
    val taxaAcerto: Double,
    /** Próxima revisão futura, ou null se nada está agendado. */
    val proximaRevisaoMillis: Long?,
    val porTema: List<TemaResumo>
) {
    companion object {
        val VAZIO = ResumoEstudo(0, 0, 0, 0, 0, 0, 0, 0.0, null, emptyList())

        fun de(cartoes: List<Flashcard>, agoraMillis: Long): ResumoEstudo {
            if (cartoes.isEmpty()) return VAZIO
            val acertos = cartoes.sumOf { it.acertos }
            val erros = cartoes.sumOf { it.erros }
            val respostas = acertos + erros
            return ResumoEstudo(
                total = cartoes.size,
                vencidos = cartoes.count { it.vencido(agoraMillis) },
                novos = cartoes.count { it.estado == EstadoCartao.NOVO },
                emAprendizado = cartoes.count { it.estado == EstadoCartao.EM_APRENDIZADO },
                dominados = cartoes.count { it.estado == EstadoCartao.DOMINADO },
                totalAcertos = acertos,
                totalErros = erros,
                taxaAcerto = if (respostas == 0) 0.0 else acertos.toDouble() / respostas,
                proximaRevisaoMillis = cartoes
                    .map { it.proximaRevisaoMillis }
                    .filter { it > agoraMillis }
                    .minOrNull(),
                porTema = cartoes.groupBy { it.tema }
                    .map { (tema, doTema) ->
                        TemaResumo(
                            tema = tema,
                            total = doTema.size,
                            dominados = doTema.count { it.dominado },
                            vencidos = doTema.count { it.vencido(agoraMillis) },
                            acertos = doTema.sumOf { it.acertos },
                            erros = doTema.sumOf { it.erros }
                        )
                    }
                    .sortedWith(compareByDescending<TemaResumo> { it.acertos }.thenBy { it.tema })
            )
        }
    }
}
