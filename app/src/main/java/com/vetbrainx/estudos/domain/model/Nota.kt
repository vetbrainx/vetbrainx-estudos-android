package com.vetbrainx.estudos.domain.model

/**
 * Nota livre de quem estuda — o caderno ao lado dos cartões.
 *
 * [id] 0 significa "ainda não salva": o repositório atribui o id real
 * ao criar. [tema] liga a nota a um tema do baralho (opcional, texto
 * livre); [tags] são etiquetas livres, como as dos cartões, e entram
 * na busca; [fixada] mantém a nota no topo da lista. Tudo fica no
 * aparelho e sai na exportação livre, como o resto dos dados.
 */
data class Nota(
    val id: Int = 0,
    val titulo: String,
    val corpo: String,
    val tema: String = "",
    val fixada: Boolean = false,
    val criadaMillis: Long = 0,
    val atualizadaMillis: Long = 0,
    val tags: List<String> = emptyList()
) {
    init {
        require(id >= 0) { "id da nota não pode ser negativo: $id" }
        require(criadaMillis >= 0 && atualizadaMillis >= 0) {
            "instantes da nota não podem ser negativos"
        }
    }
}
