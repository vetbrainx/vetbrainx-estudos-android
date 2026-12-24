package com.vetbrainx.estudos.domain.exportacao

/**
 * O que uma importação fez, número a número — a pessoa tem o direito de
 * saber o destino de cada item do arquivo dela, não só um total.
 *
 * [quaseDuplicados] são cartões com a mesma frente de um já existente
 * (ou de outro do arquivo) mas verso diferente: entraram, porque podem
 * ser correção legítima, mas merecem revisão — o relatório os conta em
 * vez de escondê-los. [integridadeVerificada] só é true quando o
 * arquivo trazia o checksum do formato v3 e ele conferiu; arquivo
 * antigo ou de outra ferramenta importa sem essa prova, e isso também
 * é dito. [declaracaoPreservada] indica que o arquivo trazia uma
 * Virada mas a declaração já existente no aparelho foi mantida.
 */
data class RelatorioImportacao(
    val formato: FormatoImportacao,
    val cartoesNovos: Int = 0,
    val cartoesDuplicados: Int = 0,
    val quaseDuplicados: Int = 0,
    val notasNovas: Int = 0,
    val notasDuplicadas: Int = 0,
    val revisoesNovas: Int = 0,
    val verificacoesNovas: Int = 0,
    val invalidos: Int = 0,
    val planoAplicado: Boolean = false,
    val declaracaoPreservada: Boolean = false,
    val integridadeVerificada: Boolean = false
) {
    /** Itens que de fato entraram (o número que a importação antiga devolvia). */
    val totalImportado: Int
        get() = cartoesNovos + notasNovas

    /**
     * Resumo em pt-BR, pronto para a tela: uma frase, sem jargão,
     * dizendo o que entrou e o que ficou de fora e por quê.
     */
    fun resumo(): String {
        val partes = mutableListOf<String>()
        when {
            cartoesNovos == 1 -> partes += "1 cartão novo"
            cartoesNovos > 1 -> partes += "$cartoesNovos cartões novos"
        }
        when {
            notasNovas == 1 -> partes += "1 nota nova"
            notasNovas > 1 -> partes += "$notasNovas notas novas"
        }
        if (revisoesNovas > 0) {
            partes += if (revisoesNovas == 1) {
                "1 revisão do histórico"
            } else {
                "$revisoesNovas revisões do histórico"
            }
        }
        if (verificacoesNovas > 0) {
            partes += if (verificacoesNovas == 1) {
                "1 dia verificado da Virada"
            } else {
                "$verificacoesNovas dias verificados da Virada"
            }
        }
        val entrada = if (partes.isEmpty()) {
            "Arquivo lido: nada novo para importar"
        } else {
            "Importado: " + partes.joinToString(", ")
        }
        val ressalvas = mutableListOf<String>()
        val duplicados = cartoesDuplicados + notasDuplicadas
        if (duplicados > 0) {
            ressalvas += if (duplicados == 1) {
                "1 duplicado ignorado"
            } else {
                "$duplicados duplicados ignorados"
            }
        }
        if (invalidos > 0) {
            ressalvas += if (invalidos == 1) {
                "1 item inválido ignorado"
            } else {
                "$invalidos itens inválidos ignorados"
            }
        }
        if (quaseDuplicados > 0) {
            ressalvas += if (quaseDuplicados == 1) {
                "1 cartão com a mesma frente e verso diferente — vale revisar"
            } else {
                "$quaseDuplicados cartões com a mesma frente e verso " +
                    "diferente — vale revisar"
            }
        }
        if (planoAplicado) ressalvas += "plano de estudo restaurado do arquivo"
        if (declaracaoPreservada) {
            ressalvas += "sua declaração da Virada foi mantida"
        }
        return if (ressalvas.isEmpty()) {
            "$entrada. Seus dados, suas regras."
        } else {
            "$entrada (${ressalvas.joinToString("; ")})."
        }
    }
}

/** De onde o arquivo importado veio, pelo conteúdo — não pela extensão. */
enum class FormatoImportacao(val rotulo: String) {
    /** Exportação deste app (objeto com formato vetbrainx-estudos). */
    PROPRIO("exportação do VetBrainX Estudos"),

    /** Lista JSON de cartões de outra ferramenta. */
    JSON_LISTA("lista JSON de cartões"),

    /** CSV/TSV com cabeçalho ou texto delimitado (inclui Anki). */
    DELIMITADO("arquivo de cartões delimitado (CSV/TSV)"),

    /** Nota(s) em Markdown com propriedades (frontmatter). */
    MARKDOWN("nota em Markdown"),

    /** Quadro .canvas: nós de texto viram notas. */
    CANVAS("quadro .canvas")
}
