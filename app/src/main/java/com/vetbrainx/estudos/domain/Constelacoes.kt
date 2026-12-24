package com.vetbrainx.estudos.domain

import com.vetbrainx.estudos.domain.model.Flashcard

/**
 * Constelações vivas: cada tema é uma estrela cujo brilho e tamanho vêm
 * do DOMÍNIO REAL (retenção + maturidade + acerto), não de contagem de
 * toques. As linhas são sinapses entre temas afins — afinidade curada
 * do baralho padrão ou aprendida das tags que a pessoa usa — e só
 * ganham força quando os dois lados dominam: conhecimento ligado,
 * não ilhas. Sinapses têm teto e força mínima: céu legível em
 * qualquer tamanho de baralho.
 */
data class EstrelaTema(
    val tema: String,
    val dominio: Double,
    val retencaoMedia: Double,
    /** 0..1 para a interface desenhar intensidade. */
    val brilho: Double,
    /** Raio relativo 0,35..1,0: estrela nova é pequena, não invisível. */
    val raioRelativo: Double,
    val total: Int,
    val dominados: Int,
    val nivel: NivelDominio,
    /** Tema vencendo e fraco: a estrela pede resgate hoje. */
    val pedeResgate: Boolean
)

data class Sinapse(
    val temaA: String,
    val temaB: String,
    /** 0..1: afinidade do par × domínio conjunto dos dois temas. */
    val forca: Double
)

data class Constelacao(
    val estrelas: List<EstrelaTema>,
    val sinapses: List<Sinapse>,
    /** Brilho do céu ponderado pelo tamanho dos temas: o retrato único. */
    val brilhoGeral: Double
)

object Constelacoes {

    /**
     * Afinidades conceituais curadas entre temas do baralho padrão
     * (pares não ordenados). Tema da pessoa não fica de fora: a
     * afinidade dele nasce das tags que ele compartilha com os outros
     * temas (ver [afinidade]) — a constelação aprende a estrutura de
     * quem estuda, não só a do baralho que veio no app.
     */
    private val afinidades: Map<Set<String>, Double> = mapOf(
        setOf("Técnicas de estudo", "Memória") to 1.0,
        setOf("Memória", "Ciências") to 0.8,
        setOf("Redação e ENEM", "Línguas") to 0.9,
        setOf("Redação e ENEM", "História e geografia") to 0.8,
        setOf("Matemática", "Ciências") to 0.9,
        setOf("Ciências", "Medicina veterinária") to 0.9,
        setOf("História e geografia", "Línguas") to 0.6,
        setOf("Técnicas de estudo", "Redação e ENEM") to 0.6,
        setOf("Técnicas de estudo", "Matemática") to 0.6
    )

    /**
     * Teto de sinapses desenhadas: com muitos temas, todos os pares
     * viram uma teia ilegível (e custo de desenho quadrático). Ficam
     * as mais fortes, em ordem determinística.
     */
    const val MAXIMO_SINAPSES = 60

    /** Afinidade mínima para uma sinapse existir (abaixo é ruído). */
    const val FORCA_MINIMA_SINAPSE = 0.02

    fun gerar(cartoes: List<Flashcard>, agoraMillis: Long): Constelacao {
        val dominios = Estatisticas.dominios(cartoes, agoraMillis)
        // Um agrupamento só: filtrar o baralho por tema era O(T·N).
        val ativosPorTema = cartoes.filter { !it.suspenso }
            .groupBy { it.tema }
        val estrelas = dominios.map { dominio ->
            val doTema = ativosPorTema[dominio.tema].orEmpty()
            EstrelaTema(
                tema = dominio.tema,
                dominio = dominio.dominio,
                retencaoMedia = dominio.retencaoMedia,
                brilho = (0.15 + 0.85 * dominio.dominio).coerceIn(0.0, 1.0),
                raioRelativo = 0.35 + 0.65 * dominio.dominio,
                total = dominio.total,
                dominados = dominio.dominados,
                nivel = dominio.nivel,
                pedeResgate = dominio.dominio < 0.45 &&
                    doTema.any { !it.novo && it.vencido(agoraMillis) }
            )
        }
        // Tags de cada tema (normalizadas): a matéria-prima da
        // afinidade aprendida entre temas da pessoa.
        val tagsPorTema = ativosPorTema.mapValues { (_, lista) ->
            lista.flatMap { it.tags }
                .map { TextoNormalizado.normalizar(it) }
                .filter { it.isNotEmpty() }
                .toSet()
        }
        val sinapses = mutableListOf<Sinapse>()
        for (i in dominios.indices) {
            for (j in i + 1 until dominios.size) {
                val a = dominios[i]
                val b = dominios[j]
                val forca = afinidade(
                    a.tema, b.tema,
                    tagsPorTema[a.tema].orEmpty(),
                    tagsPorTema[b.tema].orEmpty()
                ) * Estatisticas.forcaLigacao(a, b)
                if (forca >= FORCA_MINIMA_SINAPSE) {
                    sinapses += Sinapse(a.tema, b.tema, forca)
                }
            }
        }
        val pesoTotal = estrelas.sumOf { it.total }
        return Constelacao(
            estrelas = estrelas,
            sinapses = sinapses.sortedWith(
                compareByDescending<Sinapse> { it.forca }
                    .thenBy { it.temaA }.thenBy { it.temaB }
            ).take(MAXIMO_SINAPSES),
            // Brilho do céu ponderado pelo tamanho de cada tema: tema
            // de 2 cartões não pesa igual ao de 200.
            brilhoGeral = if (pesoTotal == 0) 0.0 else {
                estrelas.sumOf { it.brilho * it.total } / pesoTotal
            }
        )
    }

    /**
     * Afinidade entre dois temas, 0..1: a maior entre a curadoria do
     * baralho padrão e a semelhança de tags (Jaccard) dos cartões da
     * pessoa, com um piso pequeno para o céu nunca ficar sem linhas
     * quando há domínio dos dois lados.
     */
    internal fun afinidade(
        temaA: String,
        temaB: String,
        tagsA: Set<String>,
        tagsB: Set<String>
    ): Double {
        val curada = afinidades[setOf(temaA, temaB)] ?: 0.0
        val uniao = tagsA union tagsB
        val jaccard = if (uniao.isEmpty()) {
            0.0
        } else {
            (tagsA intersect tagsB).size.toDouble() / uniao.size
        }
        return maxOf(curada, jaccard, PISO_AFINIDADE)
    }

    private const val PISO_AFINIDADE = 0.35
}
