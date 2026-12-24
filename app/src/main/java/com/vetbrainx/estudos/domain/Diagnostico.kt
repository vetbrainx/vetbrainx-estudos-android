package com.vetbrainx.estudos.domain

import com.vetbrainx.estudos.domain.model.Flashcard
import java.text.Normalizer

/**
 * Diagnóstico de saúde do baralho: onde a memória está sangrando.
 *
 * Dois vilões clássicos, detectados com regras explícitas e testáveis:
 *  - SANGUESSUGA (leech): cartão que consome revisão após revisão sem
 *    consolidar — lapsos repetidos, taxa baixa, dificuldade aprendida
 *    no teto. A cura não é insistir igual: é reformular, dividir ou
 *    suspender por um tempo.
 *  - ILUSÃO DE FLUÊNCIA crônica: confiança declarada alta com acerto
 *    baixo ao longo do histórico — a pessoa acha que sabe. É o erro
 *    mais valioso de corrigir, porque contamina a autoavaliação.
 *
 * Cartão suspenso sai de todas as filas e diagnósticos de urgência:
 * suspender é uma decisão legítima de quem estuda, não um problema.
 */
enum class SaudeCartao(val rotulo: String) {
    NOVO("Novo"),
    SAUDAVEL("Saudável"),
    ATENCAO("Atenção"),
    CRITICO("Crítico — prestes a esquecer"),
    SANGUESSUGA("Sanguessuga — reformular ou suspender"),
    ILUSAO_FLUENCIA("Ilusão de fluência"),
    SUSPENSO("Suspenso por você")
}

data class DiagnosticoCartao(
    val cartaoId: Int,
    val tema: String,
    val saude: SaudeCartao,
    /** 0..1: quanto este cartão pede ação (suspenso = 0). */
    val severidade: Double,
    val motivos: List<String>,
    val recomendacao: String,
    val taxaAcerto: Double,
    val retencaoEstimada: Double
)

data class DiagnosticoBaralho(
    val total: Int,
    val ativos: Int,
    val suspensos: Int,
    val favoritos: Int,
    val novos: Int,
    val saudaveis: Int,
    val emAtencao: Int,
    val criticos: Int,
    val sanguessugas: List<DiagnosticoCartao>,
    val ilusoesFluencia: List<DiagnosticoCartao>,
    /** 0..1: retrato único da saúde do baralho ativo. */
    val indiceSaude: Double,
    val recomendacaoPrincipal: String
)

object DiagnosticoEstudo {

    /** Lapsos a partir dos quais o cartão vira sanguessuga declarado. */
    const val LAPSOS_SANGUESSUGA = 4

    fun ehSanguessuga(cartao: Flashcard): Boolean {
        if (cartao.suspenso || cartao.revisoes < 6) return false
        val taxa = cartao.acertos.toDouble() / cartao.revisoes
        return cartao.lapsos >= LAPSOS_SANGUESSUGA ||
            (cartao.erros >= 4 && taxa < 0.45) ||
            (cartao.dificuldadeEfetiva >= 0.85 && cartao.erros >= 3 &&
                cartao.sequenciaAcertos == 0)
    }

    fun suspeitaIlusaoFluencia(cartao: Flashcard): Boolean {
        // Ilusão exige declarações de verdade: média legada sem
        // contagem vale pelas revisões; contagem real manda.
        if (cartao.suspenso || cartao.revisoes < 3 ||
            CalibracaoEstudo.declaradas(cartao) < 3
        ) return false
        if (!cartao.confiancaMedia.isFinite() ||
            cartao.confiancaMedia <= 0.0
        ) return false
        val confianca = cartao.confiancaMedia.coerceIn(0.0, 5.0)
        val taxa = cartao.acertos.toDouble() / cartao.revisoes
        return (confianca >= 4.0 && taxa <= 0.60) ||
            (confianca >= 4.5 && cartao.erros >= 2)
    }

    fun diagnosticar(cartao: Flashcard, agoraMillis: Long): DiagnosticoCartao {
        val taxa = if (cartao.revisoes == 0) 0.0
        else cartao.acertos.toDouble() / cartao.revisoes
        val retencao = cartao.retencaoEstimada(agoraMillis)
        val motivos = mutableListOf<String>()

        if (cartao.suspenso) {
            return DiagnosticoCartao(
                cartao.id, cartao.tema, SaudeCartao.SUSPENSO, 0.0,
                listOf("Suspenso por decisão sua: fora das filas."),
                "Reative quando o tema voltar a importar para você.",
                taxa, retencao
            )
        }
        if (cartao.favorito) motivos += "Favorito: prioridade leve na fila."
        if (cartao.lapsos > 0) motivos += "${cartao.lapsos} lapso(s) no histórico."
        if (cartao.revisoes >= 3) {
            motivos += "Acerto histórico de ${(taxa * 100).toInt()}% " +
                "em ${cartao.revisoes} revisões."
        }

        val saude: SaudeCartao
        val severidade: Double
        val recomendacao: String
        when {
            ehSanguessuga(cartao) -> {
                saude = SaudeCartao.SANGUESSUGA
                severidade = (0.75 + 0.05 * cartao.lapsos).coerceAtMost(1.0)
                motivos += "Consome revisões sem consolidar."
                recomendacao = "Reformule a pergunta (uma ideia por cartão), " +
                    "divida em dois cartões menores ou suspenda por um " +
                    "tempo. Insistir igual não cura sanguessuga."
            }
            suspeitaIlusaoFluencia(cartao) -> {
                saude = SaudeCartao.ILUSAO_FLUENCIA
                // Severidade proporcional ao tamanho da ilusão:
                // certeza 5 com acerto 0 é pior que certeza 4 com 60%.
                val erroCalibracao = (cartao.confiancaMedia
                    .coerceIn(0.0, 5.0) / 5.0 - taxa).coerceIn(0.0, 1.0)
                severidade = (0.55 + 0.45 * erroCalibracao)
                    .coerceIn(0.55, 1.0)
                motivos += "Confiança média alta " +
                    "(${"%.1f".format(cartao.confiancaMedia)}/5) com acerto baixo."
                recomendacao = "Antes de virar, diga a resposta inteira em " +
                    "voz baixa e só então declare a confiança. O erro " +
                    "confiante é o que mais ensina."
            }
            cartao.novo -> {
                saude = SaudeCartao.NOVO
                severidade = 0.10
                recomendacao = "Estreia na cota de novos do dia, sem pressa."
            }
            cartao.vencido(agoraMillis) && retencao < 0.60 -> {
                saude = SaudeCartao.CRITICO
                severidade = (1.0 - retencao).coerceIn(0.6, 1.0)
                motivos += "Retenção estimada abaixo de 60%."
                recomendacao = "Resgatar hoje: recuperar no limite do " +
                    "esquecimento é o que mais fortalece."
            }
            (cartao.vencido(agoraMillis) && retencao < 0.82) ||
                cartao.dificuldadeEfetiva >= 0.80 -> {
                saude = SaudeCartao.ATENCAO
                severidade = 0.45
                if (cartao.dificuldadeEfetiva >= 0.80) {
                    motivos += "Dificuldade aprendida alta para você."
                }
                recomendacao = "Na fila de hoje, sem drama: revisão no " +
                    "prazo resolve."
            }
            else -> {
                saude = SaudeCartao.SAUDAVEL
                severidade = 0.15
                recomendacao = "Memória em dia. O motor avisa no prazo."
            }
        }
        return DiagnosticoCartao(
            cartao.id, cartao.tema, saude, severidade,
            motivos, recomendacao, taxa, retencao
        )
    }

    fun diagnosticarBaralho(
        cartoes: List<Flashcard>,
        agoraMillis: Long
    ): DiagnosticoBaralho {
        val diagnosticos = cartoes.map { diagnosticar(it, agoraMillis) }
        val ativos = cartoes.count { !it.suspenso }
        val porSeveridade = compareByDescending<DiagnosticoCartao> {
            it.severidade
        }.thenBy { it.cartaoId }
        val sanguessugas = diagnosticos
            .filter { it.saude == SaudeCartao.SANGUESSUGA }
            .sortedWith(porSeveridade)
        val ilusoes = diagnosticos
            .filter { it.saude == SaudeCartao.ILUSAO_FLUENCIA }
            .sortedWith(porSeveridade)
        val criticos = diagnosticos.count { it.saude == SaudeCartao.CRITICO }
        val atencao = diagnosticos.count { it.saude == SaudeCartao.ATENCAO }
        val saudaveis = diagnosticos.count { it.saude == SaudeCartao.SAUDAVEL }

        // Índice de saúde: penalidades proporcionais, sem terrorismo.
        val penalidade = if (ativos == 0) 0.0 else {
            (sanguessugas.size * 1.0 + ilusoes.size * 0.8 +
                criticos * 0.6 + atencao * 0.25) / ativos
        }
        val indice = (1.0 - penalidade).coerceIn(0.0, 1.0)

        return DiagnosticoBaralho(
            total = cartoes.size,
            ativos = ativos,
            suspensos = cartoes.count { it.suspenso },
            favoritos = cartoes.count { it.favorito && !it.suspenso },
            novos = cartoes.count { it.novo && !it.suspenso },
            saudaveis = saudaveis,
            emAtencao = atencao,
            criticos = criticos,
            sanguessugas = sanguessugas,
            ilusoesFluencia = ilusoes,
            indiceSaude = indice,
            recomendacaoPrincipal = when {
                cartoes.isEmpty() ->
                    "Baralho vazio: crie ou importe seus primeiros cartões."
                sanguessugas.isNotEmpty() ->
                    "${sanguessugas.size} cartão(ões) sanguessuga: reformular " +
                        "ou suspender libera energia para o resto do baralho."
                ilusoes.isNotEmpty() ->
                    "Há ilusão de fluência em ${ilusoes.size} cartão(ões): " +
                        "responder em voz baixa antes de virar corrige o rumo."
                criticos > 0 ->
                    "$criticos cartão(ões) em risco de esquecimento: a fila " +
                        "de hoje já começa por eles."
                ativos == 0 ->
                    "Tudo suspenso. Reative um tema quando quiser voltar."
                else ->
                    "Baralho saudável. Constância vence intensidade."
            }
        )
    }
}


/** Par de cartões quase-duplicados, com a semelhança que os denuncia. */
data class ParQuaseDuplicado(
    val cartaoAId: Int,
    val cartaoBId: Int,
    /** Jaccard dos termos da frente, 0..1 (1 = mesma pergunta). */
    val semelhanca: Double,
    val mesmoTema: Boolean
)

/**
 * Detector de quase-duplicados do baralho — conceito de biblioteca
 * bem cuidada (deduplicação local), reescrito do zero: termos da
 * frente normalizados (sem caixa/acento/palavra vazia), semelhança
 * de Jaccard, candidatos gerados por índice invertido de termos
 * (nunca o quadrado inteiro do baralho). Cartão duplicado divide a
 * memória em dois agendamentos e infla a fila: fundir ou suspender
 * um deles é decisão de quem estuda — o motor só aponta, com número.
 */
object DetectorDuplicados {

    private val vazias = setOf(
        "o", "a", "os", "as", "um", "uma", "de", "do", "da", "dos",
        "das", "em", "no", "na", "nos", "nas", "e", "ou", "que",
        "qual", "quais", "como", "por", "para", "com", "sem", "se",
        "ao", "aos", "é", "sao", "ser", "foi"
    )
    private val marcas = Regex("\\p{Mn}+")
    private val naoTermo = Regex("[^a-z0-9]+")

    fun termos(texto: String): Set<String> =
        Normalizer.normalize(texto.lowercase(), Normalizer.Form.NFD)
            .replace(marcas, "")
            .split(naoTermo)
            .filter { it.length >= 3 && it !in vazias }
            .toSet()

    fun semelhanca(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val intersecao = a.count { it in b }
        val uniao = a.size + b.size - intersecao
        return if (uniao == 0) 0.0 else intersecao.toDouble() / uniao
    }

    /**
     * Pares acima do [limiar], do mais parecido ao menos (desempate
     * por ids: mesma entrada, mesma saída). Suspensos ficam fora —
     * já foram retirados da fila por decisão da pessoa.
     */
    fun quaseDuplicados(
        cartoes: List<Flashcard>,
        limiar: Double = 0.72,
        maximoPares: Int = 50
    ): List<ParQuaseDuplicado> {
        val limiarSaneado = if (limiar.isFinite()) {
            limiar.coerceIn(0.30, 1.0)
        } else 0.72
        val ativos = cartoes.filter { !it.suspenso }
            .sortedBy { it.id }
        val termosPorCartao = ativos.associate { it.id to termos(it.frente) }
        // Índice invertido: só pares que dividem ao menos um termo
        // podem ser parecidos — o resto nem é comparado.
        val porTermo = mutableMapOf<String, MutableList<Int>>()
        for (cartao in ativos) {
            for (termo in termosPorCartao.getValue(cartao.id)) {
                porTermo.getOrPut(termo) { mutableListOf() } += cartao.id
            }
        }
        val candidatos = mutableSetOf<Pair<Int, Int>>()
        for (ids in porTermo.values) {
            for (i in ids.indices) {
                for (j in i + 1 until ids.size) {
                    candidatos += minOf(ids[i], ids[j]) to
                        maxOf(ids[i], ids[j])
                }
            }
        }
        val porId = ativos.associateBy { it.id }
        return candidatos.mapNotNull { (a, b) ->
            val semelhanca = semelhanca(
                termosPorCartao.getValue(a), termosPorCartao.getValue(b)
            )
            if (semelhanca < limiarSaneado) null else ParQuaseDuplicado(
                cartaoAId = a,
                cartaoBId = b,
                semelhanca = semelhanca,
                mesmoTema = porId.getValue(a).tema == porId.getValue(b).tema
            )
        }.sortedWith(
            compareByDescending<ParQuaseDuplicado> { it.semelhanca }
                .thenBy { it.cartaoAId }.thenBy { it.cartaoBId }
        ).take(maximoPares.coerceAtLeast(0))
    }
}
