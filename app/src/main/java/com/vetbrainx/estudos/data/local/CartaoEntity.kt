package com.vetbrainx.estudos.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.vetbrainx.estudos.domain.model.Flashcard

/**
 * Linha da tabela de cartões. Entidade é detalhe de persistência:
 * o resto do app só vê o [Flashcard] de domínio (mapeadores abaixo).
 *
 * Além do conteúdo, persiste TODO o estado adaptativo do motor
 * (estabilidade, dificuldade aprendida, sequência, lapsos, última
 * revisão, tempo e confiança médios): fechar o app não pode apagar
 * o que o motor aprendeu sobre a memória de quem estuda.
 * Índices em tema e vencimento: Constelações e fila nascem rápidas.
 *
 * v3 acrescenta a organização pessoal: [tags] (texto único, ver
 * [CodificadorTags]), [favorito], [suspenso] e [criadoPeloUsuario].
 *
 * Os @ColumnInfo(defaultValue) espelham as migrações: esquema criado
 * do zero e esquema migrado precisam ser idênticos.
 */
@Entity(
    tableName = "cartoes",
    indices = [Index("tema"), Index("proximaRevisaoMillis")]
)
data class CartaoEntity(
    @PrimaryKey val id: Int,
    val frente: String,
    val verso: String,
    val tema: String,
    @ColumnInfo(defaultValue = "''") val explicacao: String = "",
    @ColumnInfo(defaultValue = "3") val dificuldadeBase: Int = 3,
    val intervaloDias: Int,
    val proximaRevisaoMillis: Long,
    val acertos: Int,
    val erros: Int,
    @ColumnInfo(defaultValue = "0.0") val estabilidadeDias: Double = 0.0,
    @ColumnInfo(defaultValue = "-1.0") val dificuldadeAdaptada: Double = -1.0,
    @ColumnInfo(defaultValue = "0") val sequenciaAcertos: Int = 0,
    @ColumnInfo(defaultValue = "0") val lapsos: Int = 0,
    @ColumnInfo(defaultValue = "0") val ultimaRevisaoMillis: Long = 0L,
    @ColumnInfo(defaultValue = "0") val tempoMedioRespostaMillis: Long = 0L,
    @ColumnInfo(defaultValue = "0.0") val confiancaMedia: Double = 0.0,
    @ColumnInfo(defaultValue = "''") val tags: String = "",
    @ColumnInfo(defaultValue = "0") val favorito: Boolean = false,
    @ColumnInfo(defaultValue = "0") val suspenso: Boolean = false,
    @ColumnInfo(defaultValue = "0") val criadoPeloUsuario: Boolean = false
)

/**
 * Tags numa coluna só, separadas por U+001F (separador de unidade):
 * caractere de controle que nunca aparece numa tag digitada — vírgula
 * e ponto-e-vírgula aparecem. A sanitização (repositório) remove
 * caracteres de controle das tags antes de guardar.
 */
internal object CodificadorTags {
    private const val SEPARADOR = "\u001F"

    fun codificar(tags: List<String>): String =
        tags.map { it.replace(SEPARADOR, "") }
            .filter { it.isNotBlank() }
            .joinToString(SEPARADOR)

    fun decodificar(texto: String): List<String> =
        if (texto.isEmpty()) emptyList()
        else texto.split(SEPARADOR).filter { it.isNotBlank() }
}

fun CartaoEntity.paraDominio(): Flashcard = Flashcard(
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
    tags = CodificadorTags.decodificar(tags),
    favorito = favorito,
    suspenso = suspenso,
    criadoPeloUsuario = criadoPeloUsuario
)

fun Flashcard.paraEntidade(): CartaoEntity = CartaoEntity(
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
    tags = CodificadorTags.codificar(tags),
    favorito = favorito,
    suspenso = suspenso,
    criadoPeloUsuario = criadoPeloUsuario
)
