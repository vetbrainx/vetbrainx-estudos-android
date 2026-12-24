package com.vetbrainx.estudos.domain

import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Busca por semelhança de conteúdo (TF-IDF + cosseno), 100% local e
 * sem modelo pesado: encontra o cartão/nota que fala do mesmo assunto
 * mesmo quando as palavras exatas diferem — "como o cérebro guarda"
 * acha o cartão de memória. É o primeiro degrau de busca inteligente
 * com custo zero de APK/bateria; embeddings só se um dia provarem
 * valer o peso.
 *
 * Determinístico e puro: mesmo baralho + mesma consulta = mesma ordem.
 * Palavras vazias do português (de, a, o, que...) não pesam; termo
 * raro no baralho pesa mais que termo comum (é o IDF).
 */
object BuscaSemantica {

    /** Documento buscável: id estável + texto completo. */
    data class Documento(val id: Int, val texto: String)

    /** Resultado com semelhança 0..1 (cosseno). */
    data class Semelhante(val id: Int, val semelhanca: Double)

    private val vazias = setOf(
        "a", "o", "e", "de", "da", "do", "das", "dos", "em", "no", "na",
        "nos", "nas", "um", "uma", "uns", "umas", "que", "para", "por",
        "com", "sem", "se", "ao", "aos", "as", "os", "é", "ser", "como",
        "mais", "muito", "já", "ou", "quando", "onde", "qual", "quais",
        "isso", "esse", "essa", "este", "esta", "eu", "você", "ele", "ela"
    )

    /** Termos úteis de um texto: normalizados, sem vazias, 3+ letras. */
    fun termosDe(texto: String): List<String> =
        TextoNormalizado.normalizar(texto)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 && it !in vazias }

    /**
     * Documentos mais semelhantes à consulta, melhor primeiro.
     * Consulta sem termo útil ou baralho vazio devolve lista vazia.
     */
    fun buscar(
        documentos: List<Documento>,
        consulta: String,
        limite: Int = 20,
        semelhancaMinima: Double = 0.05
    ): List<Semelhante> {
        val termosConsulta = termosDe(consulta)
        if (termosConsulta.isEmpty() || documentos.isEmpty()) {
            return emptyList()
        }
        val termosPorDocumento = documentos.map { termosDe(it.texto) }
        val total = documentos.size.toDouble()
        val frequenciaDocumento = mutableMapOf<String, Int>()
        for (termos in termosPorDocumento) {
            for (termo in termos.toSet()) {
                frequenciaDocumento[termo] =
                    (frequenciaDocumento[termo] ?: 0) + 1
            }
        }
        fun idf(termo: String): Double {
            val df = frequenciaDocumento[termo]?.toDouble() ?: 0.0
            return ln((total + 1.0) / (df + 1.0)) + 1.0
        }
        fun vetor(termos: List<String>): Map<String, Double> {
            if (termos.isEmpty()) return emptyMap()
            val contagem = termos.groupingBy { it }.eachCount()
            return contagem.mapValues { (termo, vezes) ->
                (vezes.toDouble() / termos.size) * idf(termo)
            }
        }
        val vetorConsulta = vetor(termosConsulta)
        val normaConsulta = sqrt(
            vetorConsulta.values.sumOf { it * it }
        )
        if (normaConsulta == 0.0) return emptyList()

        return documentos.indices
            .mapNotNull { indice ->
                val vetorDocumento = vetor(termosPorDocumento[indice])
                if (vetorDocumento.isEmpty()) return@mapNotNull null
                var produto = 0.0
                for ((termo, peso) in vetorConsulta) {
                    produto += peso * (vetorDocumento[termo] ?: 0.0)
                }
                if (produto <= 0.0) return@mapNotNull null
                val normaDocumento = sqrt(
                    vetorDocumento.values.sumOf { it * it }
                )
                if (normaDocumento == 0.0) return@mapNotNull null
                val semelhanca = produto / (normaConsulta * normaDocumento)
                if (semelhanca < semelhancaMinima) {
                    null
                } else {
                    Semelhante(documentos[indice].id, semelhanca)
                }
            }
            .sortedWith(
                compareByDescending<Semelhante> { it.semelhanca }
                    .thenBy { it.id }
            )
            .take(limite.coerceAtLeast(1))
    }
}
