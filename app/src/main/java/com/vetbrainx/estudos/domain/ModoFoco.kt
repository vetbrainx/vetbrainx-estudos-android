package com.vetbrainx.estudos.domain

/**
 * Modo foco: sessão cronometrada com pausas, máquina de estados pura
 * (sem relógio do Android — a interface alimenta os segundos decorridos,
 * o que torna tudo testável). Ritmo nosso: blocos de foco com pausa
 * curta e, a cada quatro ciclos, pausa longa de verdade.
 */
enum class FaseFoco(val rotulo: String) {
    PRONTO("Pronto para começar"),
    FOCO("Foco"),
    PAUSA_CURTA("Pausa curta — levante, água, janela"),
    PAUSA_LONGA("Pausa longa — descanse sem tela de estudo"),
    CONCLUIDO("Sessão concluída")
}

data class ConfiguracaoFoco(
    val focoMinutos: Int = 25,
    val pausaCurtaMinutos: Int = 5,
    val pausaLongaMinutos: Int = 15,
    val ciclosAtePausaLonga: Int = 4,
    /** Meta de cartões da sessão; 0 = sem meta, só o tempo manda. */
    val metaCartoes: Int = 0
) {
    init {
        require(focoMinutos in 1..240) { "foco fora do intervalo: $focoMinutos" }
        require(pausaCurtaMinutos in 1..120) { "pausa curta inválida" }
        require(pausaLongaMinutos in 1..240) { "pausa longa inválida" }
        require(ciclosAtePausaLonga in 1..12) { "ciclos inválidos" }
        require(metaCartoes >= 0) { "meta não pode ser negativa" }
    }

    /** Sugere o tamanho do bloco pelo tamanho da fila do dia. */
    companion object {
        fun sugeridaParaFila(tamanhoFila: Int): ConfiguracaoFoco {
            val fila = tamanhoFila.coerceAtLeast(0)
            return when {
                fila <= 8 -> ConfiguracaoFoco(focoMinutos = 15, metaCartoes = fila)
                fila <= 20 -> ConfiguracaoFoco(focoMinutos = 25, metaCartoes = fila)
                else -> ConfiguracaoFoco(
                    focoMinutos = 40, pausaCurtaMinutos = 8, metaCartoes = fila
                )
            }
        }
    }
}

data class EstadoFoco(
    val configuracao: ConfiguracaoFoco = ConfiguracaoFoco(),
    val fase: FaseFoco = FaseFoco.PRONTO,
    val cicloAtual: Int = 1,
    val segundosRestantes: Int = 0,
    val pausado: Boolean = false,
    val cartoesFeitos: Int = 0,
    val acertosNaSessao: Int = 0,
    val segundosFocoTotal: Int = 0
) {
    val progressoFase: Double
        get() {
            val total = duracaoFaseSegundos(fase, configuracao)
            return if (total == 0) 1.0
            else (1.0 - segundosRestantes.toDouble() / total).coerceIn(0.0, 1.0)
        }

    val metaAtingida: Boolean
        get() = configuracao.metaCartoes > 0 &&
            cartoesFeitos >= configuracao.metaCartoes

    fun iniciar(): EstadoFoco = copy(
        fase = FaseFoco.FOCO, pausado = false,
        segundosRestantes = configuracao.focoMinutos * 60
    )

    fun pausar(): EstadoFoco = if (fase == FaseFoco.FOCO ||
        fase == FaseFoco.PAUSA_CURTA || fase == FaseFoco.PAUSA_LONGA
    ) copy(pausado = true) else this

    fun retomar(): EstadoFoco = copy(pausado = false)

    fun registrarCartao(acertou: Boolean): EstadoFoco = copy(
        cartoesFeitos = cartoesFeitos + 1,
        acertosNaSessao = acertosNaSessao + if (acertou) 1 else 0
    )

    /**
     * Avança o cronômetro; ao zerar, transita de fase sozinho. O tempo
     * que transborda uma fase NÃO se perde: ele entra na fase seguinte
     * (app em segundo plano por 10 min não congela o relógio da sessão).
     */
    fun avancar(segundos: Int = 1): EstadoFoco {
        if (pausado || segundos <= 0) return this
        if (fase == FaseFoco.PRONTO || fase == FaseFoco.CONCLUIDO) return this
        // Estado restaurado corrompido (restante negativo) não trava
        // a máquina: a fase corrente é tratada como zerada.
        var estado = if (segundosRestantes < 0) {
            copy(segundosRestantes = 0)
        } else this
        var restante = segundos
        var voltas = 0
        while (restante > 0 && voltas < 24) {
            voltas++
            if (restante < estado.segundosRestantes) {
                estado = estado.copy(
                    segundosRestantes = estado.segundosRestantes - restante,
                    segundosFocoTotal = somarSaturado(
                        estado.segundosFocoTotal,
                        if (estado.fase == FaseFoco.FOCO) restante else 0
                    )
                )
                restante = 0
            } else {
                restante -= estado.segundosRestantes
                val base = estado.copy(
                    segundosFocoTotal = somarSaturado(
                        estado.segundosFocoTotal,
                        if (estado.fase == FaseFoco.FOCO) {
                            estado.segundosRestantes
                        } else 0
                    )
                )
                estado = when (estado.fase) {
                    FaseFoco.FOCO -> {
                        val pausaLonga = estado.cicloAtual %
                            estado.configuracao.ciclosAtePausaLonga == 0
                        base.copy(
                            fase = if (pausaLonga) FaseFoco.PAUSA_LONGA
                            else FaseFoco.PAUSA_CURTA,
                            segundosRestantes = (if (pausaLonga) {
                                estado.configuracao.pausaLongaMinutos
                            } else estado.configuracao.pausaCurtaMinutos) * 60
                        )
                    }
                    FaseFoco.PAUSA_CURTA, FaseFoco.PAUSA_LONGA -> base.copy(
                        fase = FaseFoco.FOCO,
                        cicloAtual = estado.cicloAtual + 1,
                        segundosRestantes = estado.configuracao.focoMinutos * 60
                    )
                    else -> base
                }
            }
        }
        return estado
    }

    fun encerrar(): EstadoFoco = copy(
        fase = FaseFoco.CONCLUIDO, segundosRestantes = 0, pausado = false
    )

    /** Frase da dupla guia para a fase: a pata branca guarda a calma e o
     *  foco; a coelha preta guarda o ritmo e a constância. Sem bronca. */
    fun fraseGuia(): String = when {
        fase == FaseFoco.PRONTO -> "Um bloco de cada vez. A pata branca marca o tempo, sem pressa."
        pausado -> "Pausado sem culpa. Retome quando respirar."
        fase == FaseFoco.FOCO && metaAtingida ->
            "Meta da sessão atingida. O resto é bônus, não obrigação."
        fase == FaseFoco.FOCO -> "Só este cartão. O resto espera lá fora."
        fase == FaseFoco.PAUSA_CURTA -> "Pausa é parte do estudo: é nela que fixa."
        fase == FaseFoco.PAUSA_LONGA -> "Descanso longo, memória trabalhando sozinha."
        else -> "Sessão fechada. Cada cartão já tem retorno marcado no prazo dele."
    }

    companion object {
        private fun somarSaturado(a: Int, b: Int): Int =
            if (b > 0 && a > Int.MAX_VALUE - b) Int.MAX_VALUE else a + b

        fun duracaoFaseSegundos(fase: FaseFoco, config: ConfiguracaoFoco): Int =
            when (fase) {
                FaseFoco.FOCO -> config.focoMinutos * 60
                FaseFoco.PAUSA_CURTA -> config.pausaCurtaMinutos * 60
                FaseFoco.PAUSA_LONGA -> config.pausaLongaMinutos * 60
                else -> 0
            }
    }
}
