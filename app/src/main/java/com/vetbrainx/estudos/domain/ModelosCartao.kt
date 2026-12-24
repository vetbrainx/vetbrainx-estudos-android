package com.vetbrainx.estudos.domain

/**
 * Modelos guiados de cartão: a forma da pergunta ensina a pensar.
 * Definição, comparação, causa-efeito, caso e fórmula são os moldes
 * que transformam leitura em recuperação ativa — a pessoa preenche os
 * campos e o cartão nasce bem formado, em vez de encarar a frente em
 * branco. Reescrito do zero como gerador puro: modelo + campos ->
 * frente/verso/explicação prontos para o editor revisar.
 */
enum class ModeloCartao(
    val rotulo: String,
    val descricao: String,
    /** Campos que a pessoa preenche, na ordem. */
    val campos: List<String>
) {
    DEFINICAO(
        "Definição",
        "O que é, com as suas palavras",
        listOf("conceito", "definicao", "exemplo")
    ),
    COMPARACAO(
        "Comparação",
        "Dois conceitos lado a lado: semelhança e diferença",
        listOf("conceitoA", "conceitoB", "semelhanca", "diferenca")
    ),
    CAUSA_EFEITO(
        "Causa e efeito",
        "Por que acontece e o que muda depois",
        listOf("causa", "efeito", "mecanismo")
    ),
    CASO(
        "Caso",
        "Uma situação concreta para decidir",
        listOf("situacao", "pergunta", "resposta", "justificativa")
    ),
    FORMULA(
        "Fórmula",
        "A relação, cada símbolo e quando usar",
        listOf("nome", "formula", "simbolos", "quandoUsar")
    ),
    PROCESSO(
        "Processo",
        "Etapas em ordem, sem pular o meio",
        listOf("processo", "etapas", "resultado")
    )
}

/** Cartão gerado por um modelo, pronto para revisão no editor. */
data class CartaoGerado(
    val frente: String,
    val verso: String,
    val explicacao: String
)

object GeradorModeloCartao {

    /**
     * Gera frente/verso/explicação a partir dos campos preenchidos.
     * Campo faltando vira marcador visível "[preencher: campo]" —
     * nunca texto inventado fingindo ser da pessoa.
     */
    fun gerar(
        modelo: ModeloCartao,
        campos: Map<String, String>
    ): CartaoGerado {
        fun campo(nome: String): String =
            campos[nome]?.trim()?.takeIf { it.isNotEmpty() }
                ?: "[preencher: $nome]"
        return when (modelo) {
            ModeloCartao.DEFINICAO -> CartaoGerado(
                frente = "O que é ${campo("conceito")}?",
                verso = campo("definicao"),
                explicacao = "Exemplo: ${campo("exemplo")}"
            )
            ModeloCartao.COMPARACAO -> CartaoGerado(
                frente = "Qual é a diferença entre ${campo("conceitoA")} " +
                    "e ${campo("conceitoB")}?",
                verso = campo("diferenca"),
                explicacao = "Em comum: ${campo("semelhanca")}"
            )
            ModeloCartao.CAUSA_EFEITO -> CartaoGerado(
                frente = "Por que ${campo("causa")} leva a ${campo("efeito")}?",
                verso = campo("mecanismo"),
                explicacao = "Causa: ${campo("causa")}. Efeito: ${campo("efeito")}."
            )
            ModeloCartao.CASO -> CartaoGerado(
                frente = "${campo("situacao")} ${campo("pergunta")}",
                verso = campo("resposta"),
                explicacao = campo("justificativa")
            )
            ModeloCartao.FORMULA -> CartaoGerado(
                frente = "Como se calcula ${campo("nome")}?",
                verso = campo("formula"),
                explicacao = "Símbolos: ${campo("simbolos")}. " +
                    "Quando usar: ${campo("quandoUsar")}."
            )
            ModeloCartao.PROCESSO -> CartaoGerado(
                frente = "Quais são as etapas de ${campo("processo")}, em ordem?",
                verso = campo("etapas"),
                explicacao = "Resultado: ${campo("resultado")}."
            )
        }
    }
}
