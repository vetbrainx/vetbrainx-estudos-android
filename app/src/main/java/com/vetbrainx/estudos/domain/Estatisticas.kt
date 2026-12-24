package com.vetbrainx.estudos.domain

import com.vetbrainx.estudos.domain.model.Flashcard
import kotlin.math.ln
import kotlin.math.sqrt

/** Nível de domínio de um tema — a estrela da constelação ganha corpo. */
enum class NivelDominio(val rotulo: String) {
    SEMENTE("Semente"), BROTANDO("Brotando"), FIRME("Firme"),
    CONSTELACAO("Constelação")
}

data class DominioTema(
    val tema: String,
    val total: Int,
    val dominados: Int,
    val novos: Int,
    /** 0..1: mistura de retenção atual, maturidade e acerto suavizado. */
    val dominio: Double,
    val retencaoMedia: Double,
    val taxaAcerto: Double,
    val nivel: NivelDominio,
    /** Suspensos do tema: fora do domínio, contados à parte. */
    val suspensos: Int = 0,
    val favoritos: Int = 0
)

data class PontoCurva(val dias: Double, val retencao: Double)

data class ResumoAvancadoEstudo(
    val totalCartoes: Int,
    val vencidos: Int,
    val novos: Int,
    val dominados: Int,
    val totalRespostas: Int,
    val taxaAcerto: Double,
    /** Retenção média estimada dos cartões já aprendidos (0..1). */
    val retencaoMedia: Double,
    val sequenciaAtualDias: Int,
    val maiorSequenciaDias: Int,
    val dominiosPorTema: List<DominioTema>,
    /** Carga prevista: quantos cartões vencem em cada um dos próximos dias. */
    val previsaoProximosDias: List<Int>,
    val suspensos: Int = 0,
    val favoritos: Int = 0,
    /** Domínio médio ponderado pelo tamanho de cada tema (0..1). */
    val dominioPonderado: Double = 0.0,
    /** Saúde do baralho ativo (ver DiagnosticoEstudo), 0..1. */
    val indiceSaude: Double = 1.0
)

/**
 * Estatísticas avançadas, todas derivadas do estado dos cartões —
 * nenhuma exige servidor: posse vitalícia também nos números.
 */
object Estatisticas {

    /** Cartão dominado: intervalo maduro (3+ semanas) com sequência viva. */
    fun dominado(cartao: Flashcard): Boolean =
        cartao.intervaloDias >= 21 && cartao.sequenciaAcertos >= 3

    fun dominioTema(tema: String, cartoes: List<Flashcard>, agoraMillis: Long): DominioTema {
        // Suspenso não entra no domínio: é pausa decidida, não fracasso.
        val ativos = cartoes.filter { !it.suspenso }
        val aprendidos = ativos.filter { it.aprendido }
        val retencao = if (aprendidos.isEmpty()) 0.0
        else aprendidos.map { it.retencaoEstimada(agoraMillis) }.average()
        val acertos = ativos.sumOf { it.acertos }
        val respostas = ativos.sumOf { it.revisoes }
        // Acerto suavizado (prior 2/4): tema novo não nasce 0% nem 100%.
        val taxaSuavizada = (acertos + 2.0) / (respostas + 4.0)
        // Maturidade: log do intervalo médio — sair de 1→7 dias pesa mais
        // que sair de 90→180; domínio é curva, não contagem bruta.
        val maturidade = if (aprendidos.isEmpty()) 0.0 else {
            val mediaLog = aprendidos.map {
                ln(1.0 + maxOf(it.intervaloDias, 0))
            }.average()
            (mediaLog / ln(1.0 + 60.0)).coerceIn(0.0, 1.0)
        }
        val cobertura = if (ativos.isEmpty()) 0.0
        else aprendidos.size.toDouble() / ativos.size
        val dominio = (0.40 * retencao + 0.30 * maturidade +
            0.20 * taxaSuavizada + 0.10 * cobertura).coerceIn(0.0, 1.0)
        return DominioTema(
            tema = tema,
            total = ativos.size,
            dominados = ativos.count { dominado(it) },
            novos = ativos.count { it.novo },
            dominio = dominio,
            retencaoMedia = retencao,
            taxaAcerto = if (respostas == 0) 0.0 else acertos.toDouble() / respostas,
            nivel = when {
                dominio >= 0.80 -> NivelDominio.CONSTELACAO
                dominio >= 0.58 -> NivelDominio.FIRME
                dominio >= 0.32 -> NivelDominio.BROTANDO
                else -> NivelDominio.SEMENTE
            },
            suspensos = cartoes.size - ativos.size,
            favoritos = ativos.count { it.favorito }
        )
    }

    fun dominios(cartoes: List<Flashcard>, agoraMillis: Long): List<DominioTema> =
        // Agrupa TODOS (inclusive suspensos): dominioTema separa ativos
        // de suspensos — filtrar antes zerava DominioTema.suspensos e
        // sumia com tema inteiro suspenso do retrato.
        cartoes.groupBy { it.tema }
            .map { (tema, lista) -> dominioTema(tema, lista, agoraMillis) }
            // Desempate por tema: permutar a entrada não permuta a saída.
            .sortedWith(
                compareByDescending<DominioTema> { it.dominio }
                    .thenBy { it.tema }
            )

    /**
     * Curva de esquecimento média do baralho aprendido, dia a dia a
     * partir de AGORA: o ponto 0 é a retenção atual e cada ponto soma
     * o tempo já decorrido desde a última revisão. (A versão sem
     * relógio media a partir da última revisão de cada cartão e
     * desenhava uma curva otimista demais para cartão vencido.)
     */
    fun curvaEsquecimento(
        cartoes: List<Flashcard>,
        agoraMillis: Long,
        dias: List<Double> = listOf(0.0, 1.0, 3.0, 7.0, 14.0, 30.0, 60.0, 90.0)
    ): List<PontoCurva> {
        val aprendidos = cartoes.filter { it.aprendido && !it.suspenso }
        return dias.map { d ->
            val horizonte = if (d.isFinite()) d.coerceAtLeast(0.0) else 0.0
            PontoCurva(
                d,
                if (aprendidos.isEmpty()) 0.0 else aprendidos.map {
                    it.retencaoEstimada(
                        MotorEspacamento.somarMillis(
                            agoraMillis,
                            (horizonte * Flashcard.DIA_MILLIS).toLong()
                        )
                    )
                }.average()
            )
        }
    }

    /** Compatibilidade: sem relógio, curva a partir da última revisão. */
    fun curvaEsquecimento(
        cartoes: List<Flashcard>,
        dias: List<Double> = listOf(0.0, 1.0, 3.0, 7.0, 14.0, 30.0, 60.0, 90.0)
    ): List<PontoCurva> {
        val aprendidos = cartoes.filter { it.aprendido && !it.suspenso }
        return dias.map { d ->
            PontoCurva(
                d,
                if (aprendidos.isEmpty()) 0.0
                else aprendidos.map { MotorEspacamento.retencaoEm(it, d) }.average()
            )
        }
    }

    /**
     * Sequência de dias estudados. Hoje ainda não estudado não quebra a
     * sequência: ela conta a partir de ontem e espera a pessoa chegar.
     * @param diasEstudados dias epoch (millis / DIA_MILLIS) com estudo.
     */
    fun sequenciaAtual(diasEstudados: Set<Long>, hojeEpochDia: Long): Int {
        var dia = if (hojeEpochDia in diasEstudados) hojeEpochDia
        else hojeEpochDia - 1
        var sequencia = 0
        while (dia in diasEstudados) {
            sequencia++; dia--
        }
        return sequencia
    }

    fun maiorSequencia(diasEstudados: Set<Long>): Int {
        if (diasEstudados.isEmpty()) return 0
        val ordenados = diasEstudados.sorted()
        var maior = 1
        var atual = 1
        for (i in 1 until ordenados.size) {
            atual = if (ordenados[i] == ordenados[i - 1] + 1) atual + 1 else 1
            maior = maxOf(maior, atual)
        }
        return maior
    }

    /** Quantos cartões vencem hoje, amanhã, ... (índice = dias a partir de hoje). */
    fun previsaoCarga(
        cartoes: List<Flashcard>,
        agoraMillis: Long,
        dias: Int = 7
    ): List<Int> {
        require(dias in 1..90) { "dias de previsão fora de 1..90: $dias" }
        val carga = MutableList(dias) { 0 }
        for (cartao in cartoes) {
            if (cartao.novo || cartao.suspenso) continue
            // floor (não truncamento): vencido há 36h é dia -2 -> hoje,
            // e vencendo em 36h é amanhã — mesma régua do PrevisorCarga.
            val deslocamento = Math.floorDiv(
                cartao.proximaRevisaoMillis - agoraMillis,
                Flashcard.DIA_MILLIS
            ).toInt()
            when {
                deslocamento < 0 -> carga[0]++
                deslocamento < dias -> carga[deslocamento]++
            }
        }
        return carga
    }

    fun resumo(
        cartoes: List<Flashcard>,
        diasEstudados: Set<Long>,
        agoraMillis: Long
    ): ResumoAvancadoEstudo {
        val ativos = cartoes.filter { !it.suspenso }
        val aprendidos = ativos.filter { it.aprendido }
        val respostas = ativos.sumOf { it.revisoes }
        val dominios = dominios(cartoes, agoraMillis)
        val pesoTemas = dominios.sumOf { it.total }
        return ResumoAvancadoEstudo(
            totalCartoes = cartoes.size,
            vencidos = ativos.count { it.vencido(agoraMillis) && !it.novo },
            novos = ativos.count { it.novo },
            dominados = ativos.count { dominado(it) },
            totalRespostas = respostas,
            taxaAcerto = if (respostas == 0) 0.0
            else ativos.sumOf { it.acertos }.toDouble() / respostas,
            retencaoMedia = if (aprendidos.isEmpty()) 0.0
            else aprendidos.map { it.retencaoEstimada(agoraMillis) }.average(),
            sequenciaAtualDias = sequenciaAtual(
                diasEstudados, agoraMillis / Flashcard.DIA_MILLIS
            ),
            maiorSequenciaDias = maiorSequencia(diasEstudados),
            dominiosPorTema = dominios,
            previsaoProximosDias = previsaoCarga(cartoes, agoraMillis),
            suspensos = cartoes.size - ativos.size,
            favoritos = ativos.count { it.favorito },
            dominioPonderado = if (pesoTemas == 0) 0.0 else {
                dominios.sumOf { it.dominio * it.total } / pesoTemas
            },
            indiceSaude = DiagnosticoEstudo
                .diagnosticarBaralho(cartoes, agoraMillis).indiceSaude
        )
    }

    /** Força de ligação entre dois temas: domínio conjunto (média geométrica). */
    fun forcaLigacao(a: DominioTema, b: DominioTema): Double {
        fun saneado(d: Double) =
            if (d.isFinite()) d.coerceIn(0.0, 1.0) else 0.0
        return sqrt(saneado(a.dominio) * saneado(b.dominio))
    }
}
