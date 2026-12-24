package com.vetbrainx.estudos.domain.comum

/**
 * Erros do domínio, com mensagem pronta para a pessoa (pt-BR, sem culpa).
 *
 * Contrato: toda falha esperada de uma operação do repositório chega à
 * UI como um destes tipos dentro de [Resultado.Falha] — nunca como
 * exceção crua de banco, parser ou modelo. [mensagem] é sempre texto
 * exibível (nunca vazia, nunca jargão de programador); a causa técnica,
 * quando existe, fica em [Throwable.cause] para diagnóstico, não para a
 * tela. Cancelamento de corrotina NÃO é um ErroEstudo: ele sempre
 * propaga como CancellationException (ver CartoesRepositoryImpl).
 */
sealed class ErroEstudo(val mensagem: String, causa: Throwable? = null) :
    Exception(mensagem, causa) {

    init {
        require(mensagem.isNotBlank()) { "mensagem de erro não pode ser vazia" }
    }

    /** O banco local falhou ao ler/gravar; nada foi aplicado pela metade. */
    class Persistencia(causa: Throwable) : ErroEstudo(
        "Não consegui guardar seu progresso agora. Nada foi perdido — tente de novo.",
        causa
    )

    class CartaoNaoEncontrado(val cartaoId: Int) : ErroEstudo(
        "Este cartão não está mais no baralho."
    )

    class NotaNaoEncontrada(val notaId: Int) : ErroEstudo(
        "Esta nota não está mais no caderno."
    )

    /** Entrada inválida da pessoa ou de arquivo importado; [detalhe] é exibível. */
    class Validacao(detalhe: String) : ErroEstudo(detalhe)

    class CartaoSuspenso(val cartaoId: Int) : ErroEstudo(
        "Este cartão está suspenso. Reative para voltar a revisar."
    )
}
