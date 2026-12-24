package com.vetbrainx.estudos.domain

import com.vetbrainx.estudos.domain.model.Flashcard
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Calibração por histórico: o motor aprende com a PESSOA, não só com
 * cada cartão. Quem acerta muito e sabe que sabe pode espaçar mais;
 * quem erra com certeza (ilusão de fluência recorrente) precisa voltar
 * mais cedo, mesmo quando um cartão isolado parece fácil.
 *
 * Tudo é derivado do estado local dos cartões — nenhum dado sai do
 * aparelho e nenhuma conta é exigida (posse vitalícia também aqui).
 * Com pouca amostra o perfil encolhe para o neutro: estatística honesta
 * não finge certeza com três respostas.
 */
enum class NivelPerfil(val rotulo: String) {
    SEM_DADOS("Ainda conhecendo seu ritmo"),
    EM_FORMACAO("Perfil em formação"),
    FORTE_E_CALIBRADO("Memória forte e autoconhecimento afiado"),
    FORTE_SUBCONFIANTE("Você sabe mais do que imagina"),
    SUPERCONFIANTE("Certeza maior que o acerto: atenção à ilusão de fluência"),
    FRAGIL("Memória pedindo revisões mais próximas")
}

data class PerfilAprendizagem(
    /** Respostas que sustentam este perfil (amostra real). */
    val respostas: Int,
    /** Respostas com confiança declarada (amostra da calibração). */
    val respostasComConfianca: Int,
    val taxaAcerto: Double,
    /** Confiança média declarada 1..5; 0 quando nunca declarada. */
    val confiancaMedia: Double,
    /**
     * Erro de calibração com sinal, -1..1: positivo = confiança acima
     * do acerto real (superconfiança); negativo = sabe mais do que crê.
     */
    val erroCalibracao: Double,
    /** 0..1: 1 = confiança e resultado andam juntos. */
    val qualidadeCalibracao: Double,
    val tempoMedioRespostaMillis: Long,
    /**
     * Multiplicador aplicado aos intervalos (0,75..1,20): perfil forte
     * espaça mais; perfil frágil ou superconfiante volta mais cedo.
     */
    val fatorIntervalo: Double,
    /** Retenção alvo pessoal (0,84..0,93) para revisar no ponto certo. */
    val retencaoAlvo: Double,
    val nivel: NivelPerfil,
    val recomendacao: String,
    /**
     * Margem de erro aproximada (±) da taxa de acerto na amostra
     * atual: ~1,96·√(p(1−p)/n). É a honestidade estatística do
     * perfil — com poucas respostas, a taxa é uma faixa, não um fato.
     */
    val margemErroTaxa: Double = 0.0,
    /**
     * 0..1: quanto a amostra sustenta o perfil (n/(n+30), o mesmo
     * peso do encolhimento). A interface pode mostrar "perfil
     * confiável" só quando isto está alto.
     */
    val confiabilidade: Double = 0.0
) {
    companion object {
        val NEUTRO = PerfilAprendizagem(
            respostas = 0, respostasComConfianca = 0, taxaAcerto = 0.0,
            confiancaMedia = 0.0, erroCalibracao = 0.0,
            qualidadeCalibracao = 0.0, tempoMedioRespostaMillis = 0L,
            fatorIntervalo = 1.0, retencaoAlvo = MotorEspacamento.RETENCAO_ALVO,
            nivel = NivelPerfil.SEM_DADOS,
            recomendacao = "Responda a alguns cartões declarando sua " +
                "confiança: o motor passa a espaçar no seu ritmo real."
        )
    }
}

/** Calibração de um tema: onde a ilusão de fluência mora. */
data class CalibracaoTema(
    val tema: String,
    val respostas: Int,
    val taxaAcerto: Double,
    val confiancaMedia: Double,
    val erroCalibracao: Double,
    /** Confiança alta com acerto baixo e amostra suficiente. */
    val ilusaoSuspeita: Boolean
)

object CalibracaoEstudo {

    /** Abaixo disto o perfil é só uma hipótese gentil. */
    const val AMOSTRA_MINIMA = 12

    fun perfil(cartoes: List<Flashcard>): PerfilAprendizagem {
        val revisados = cartoes.filter { it.revisoes > 0 }
        val respostas = revisados.sumOf { it.revisoes }
        if (respostas == 0) return PerfilAprendizagem.NEUTRO

        val acertos = revisados.sumOf { it.acertos }
        val taxa = acertos.toDouble() / respostas

        val comConfianca = revisados.filter { confiancaValida(it) }
        // Amostra da calibração = respostas DECLARADAS, não revisões:
        // quem nunca declara não empresta amostra ao perfil.
        val respostasComConfianca = comConfianca.sumOf { declaradas(it) }
        val confianca = if (respostasComConfianca == 0) 0.0 else {
            comConfianca.sumOf { confiancaSaneada(it) * declaradas(it) } /
                respostasComConfianca
        }
        // Taxa comparável só no subconjunto com confiança declarada,
        // para não misturar amostras diferentes no erro de calibração.
        // Aproximação declarada: sem registro por resposta, o acerto
        // das declaradas é estimado pela taxa dos cartões que declaram
        // (ponderada pelas declarações), não por acertos/declaradas —
        // essa razão passaria de 1 quando só parte declarou.
        val taxaComConfianca = if (respostasComConfianca == 0) taxa else {
            comConfianca.sumOf {
                it.acertos.toDouble() / it.revisoes * declaradas(it)
            } / respostasComConfianca
        }
        val erro = if (respostasComConfianca == 0) 0.0
        else (confianca / 5.0 - taxaComConfianca).coerceIn(-1.0, 1.0)
        val qualidade = if (respostasComConfianca == 0) 0.0
        else (1.0 - abs(erro) * 1.6).coerceIn(0.0, 1.0)

        val comTempo = revisados.filter { it.tempoMedioRespostaMillis > 0L }
        // Média ponderada em Double: tempo * revisoes em Long
        // transbordaria num histórico extremo ou corrompido.
        val tempoMedio = if (comTempo.isEmpty()) 0L else {
            (comTempo.sumOf {
                it.tempoMedioRespostaMillis.toDouble() * it.revisoes
            } / comTempo.sumOf { it.revisoes }).toLong()
        }

        // Encolhimento bayesiano simples: pouca amostra, pouco desvio
        // do neutro. Com 30 respostas o perfil já manda metade do ajuste.
        val peso = respostas.toDouble() / (respostas + 30.0)
        var fatorBruto = 1.0 + (taxa - 0.78) * 0.55
        // Superconfiança comprovada encurta: o que parece sabido, não está.
        if (erro > 0.12) fatorBruto -= (erro - 0.12) * 0.45
        // Subconfiança com acerto alto permite espaçar um pouco mais.
        if (erro < -0.15 && taxa >= 0.80) fatorBruto += 0.04
        val fator = (1.0 + (fatorBruto - 1.0) * peso).coerceIn(0.75, 1.20)

        val alvoBruto = when {
            taxa < 0.60 -> 0.93
            taxa < 0.72 -> 0.91
            taxa < 0.85 -> 0.88
            else -> 0.85
        } + if (erro > 0.18) 0.01 else 0.0
        val alvo = (MotorEspacamento.RETENCAO_ALVO +
            (alvoBruto - MotorEspacamento.RETENCAO_ALVO) * peso)
            .coerceIn(0.84, 0.93)

        val nivel = when {
            respostas < AMOSTRA_MINIMA -> NivelPerfil.EM_FORMACAO
            erro > 0.18 && respostasComConfianca >= AMOSTRA_MINIMA ->
                NivelPerfil.SUPERCONFIANTE
            taxa < 0.62 -> NivelPerfil.FRAGIL
            erro < -0.18 && taxa >= 0.78 -> NivelPerfil.FORTE_SUBCONFIANTE
            taxa >= 0.80 -> NivelPerfil.FORTE_E_CALIBRADO
            else -> NivelPerfil.EM_FORMACAO
        }

        return PerfilAprendizagem(
            respostas = respostas,
            respostasComConfianca = respostasComConfianca,
            taxaAcerto = taxa,
            confiancaMedia = confianca,
            erroCalibracao = erro,
            qualidadeCalibracao = qualidade,
            tempoMedioRespostaMillis = tempoMedio,
            fatorIntervalo = fator,
            retencaoAlvo = alvo,
            nivel = nivel,
            recomendacao = when (nivel) {
                NivelPerfil.SUPERCONFIANTE ->
                    "Sua certeza está acima do acerto. Antes de virar o " +
                        "cartão, tente dizer a resposta inteira em voz baixa: " +
                        "é o antídoto da ilusão de fluência."
                NivelPerfil.FRAGIL ->
                    "O motor encurtou seus intervalos de propósito: voltar " +
                        "mais cedo agora é o que constrói a memória depois."
                NivelPerfil.FORTE_SUBCONFIANTE ->
                    "Você acerta mais do que a confiança sugere. Pode " +
                        "confiar no primeiro impulso com mais frequência."
                NivelPerfil.FORTE_E_CALIBRADO ->
                    "Ritmo forte e honesto: o motor espaça mais porque " +
                        "sua memória comprovou que aguenta."
                else ->
                    "Perfil em formação: cada resposta com confiança " +
                        "declarada afina o espaçamento ao seu ritmo."
            },
            margemErroTaxa = 1.96 * sqrt(taxa * (1.0 - taxa) / respostas),
            confiabilidade = peso
        )
    }

    /**
     * Respostas declaradas de um cartão: a contagem real quando
     * existe; legado (média sem contagem) aproxima pelas revisões.
     * Contagem corrompida maior que as revisões é limitada a elas.
     */
    internal fun declaradas(cartao: Flashcard): Int = when {
        cartao.respostasComConfianca > 0 ->
cartao.respostasComConfianca.coerceAtMost(cartao.revisoes)
        confiancaValida(cartao) -> cartao.revisoes
        else -> 0
    }

    /** Confiança declarada utilizável: finita e positiva. */
    private fun confiancaValida(cartao: Flashcard): Boolean =
        cartao.confiancaMedia.isFinite() && cartao.confiancaMedia > 0.0

    /** Confiança limitada à escala 0..5 (corrompida não distorce). */
    private fun confiancaSaneada(cartao: Flashcard): Double =
        cartao.confiancaMedia.coerceIn(0.0, 5.0)

    /** Calibração tema a tema, do mais superconfiante ao mais honesto. */
    fun porTema(cartoes: List<Flashcard>): List<CalibracaoTema> =
        cartoes.filter { it.revisoes > 0 }
            .groupBy { it.tema }
            .map { (tema, lista) ->
                val respostas = lista.sumOf { it.revisoes }
                val taxa = lista.sumOf { it.acertos }.toDouble() / respostas
                val comConfianca = lista.filter { confiancaValida(it) }
                val respostasConf = comConfianca.sumOf { declaradas(it) }
                val confianca = if (respostasConf == 0) 0.0 else {
                    comConfianca.sumOf {
                        confiancaSaneada(it) * declaradas(it)
                    } / respostasConf
                }
                // Erro de calibração só no subconjunto com confiança
                // declarada (como no perfil): misturar amostras faria
                // respostas antigas sem confiança fingirem ilusão —
                // ou escondê-la.
                val taxaComConfianca = if (respostasConf == 0) taxa else {
                    comConfianca.sumOf {
                        it.acertos.toDouble() / it.revisoes * declaradas(it)
                    } / respostasConf
                }
                val erro = if (respostasConf == 0) 0.0
                else (confianca / 5.0 - taxaComConfianca)
                    .coerceIn(-1.0, 1.0)
                CalibracaoTema(
                    tema = tema,
                    respostas = respostas,
                    taxaAcerto = taxa,
                    confiancaMedia = confianca,
                    erroCalibracao = erro,
                    ilusaoSuspeita = respostasConf >= 6 &&
                        confianca >= 3.8 && taxaComConfianca <= 0.65
                )
            }
            .sortedWith(
                compareByDescending<CalibracaoTema> { it.erroCalibracao }
                    .thenBy { it.tema }
            )

    /**
     * Probabilidade estimada de acertar este cartão agora, combinando
     * retenção do cartão com o perfil da pessoa. Cartão novo parte de
     * uma base modesta modulada pela dificuldade do conteúdo.
     *
     * Regularização: a retenção (modelo de tempo) é misturada ao
     * histórico suavizado do próprio cartão — prior Beta(2,2), peso
     * crescente com as revisões. Um cartão que sempre cai não ganha
     * 99% só porque foi revisado ontem; um cartão sólido não zera só
     * porque atrasou. Os dois sinais contam, nenhum manda sozinho.
     */
    fun probabilidadeAcerto(
        cartao: Flashcard,
        agoraMillis: Long,
        perfil: PerfilAprendizagem = PerfilAprendizagem.NEUTRO
    ): Double {
        val taxaPerfil = if (perfil.taxaAcerto.isFinite()) {
            perfil.taxaAcerto.coerceIn(0.0, 1.0)
        } else 0.75
        val erroPerfil = if (perfil.erroCalibracao.isFinite()) {
            perfil.erroCalibracao.coerceIn(-1.0, 1.0)
        } else 0.0
        if (cartao.novo) {
            val base = 0.62 - 0.06 * (cartao.dificuldadeBase - 1)
            val ajustePerfil = if (perfil.respostas >= AMOSTRA_MINIMA) {
                (taxaPerfil - 0.75) * 0.20
            } else 0.0
            return (base + ajustePerfil).coerceIn(0.15, 0.85)
        }
        val retencao = cartao.retencaoEstimada(agoraMillis)
        val historicoSuavizado = (cartao.acertos.coerceAtLeast(0) + 2.0) /
            (cartao.revisoes.coerceAtLeast(0) + 4.0)
        val pesoRetencao = 0.65
        val combinada = pesoRetencao * retencao +
            (1.0 - pesoRetencao) * historicoSuavizado
        // Superconfiança histórica desconta a retenção aparente.
        val desconto = if (erroPerfil > 0.12) {
            (erroPerfil - 0.12) * 0.25
        } else 0.0
        return (combinada - desconto).coerceIn(0.02, 0.99)
    }
}
