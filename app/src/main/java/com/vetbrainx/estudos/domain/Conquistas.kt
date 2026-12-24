package com.vetbrainx.estudos.domain

import com.vetbrainx.estudos.domain.model.Flashcard

/**
 * Conquistas e marcos: micro-recompensa com significado, não confete
 * vazio. Cada marco mede um comportamento real de quem estuda —
 * constância, recuperação, calibração, domínio — e mostra o progresso
 * até o próximo, para o loop de retorno ter sempre um degrau visível.
 */
data class Conquista(
    val id: String,
    val titulo: String,
    val descricao: String,
    val desbloqueada: Boolean,
    /** 0..1 até desbloquear (1 quando desbloqueada). */
    val progresso: Double,
    val textoProgresso: String,
    /** Família do marco: Constância, Domínio, Calibração, Autoria, Virada. */
    val categoria: String = "Constância"
)

object Conquistas {

    fun avaliar(
        cartoes: List<Flashcard>,
        diasEstudados: Set<Long>,
        agoraMillis: Long
    ): List<Conquista> {
        val respostas = cartoes.sumOf { it.revisoes }
        val acertos = cartoes.sumOf { it.acertos }
        val dominados = cartoes.count { Estatisticas.dominado(it) }
        val sequencia = Estatisticas.sequenciaAtual(
            diasEstudados, agoraMillis / Flashcard.DIA_MILLIS
        )
        val maiorSequencia = Estatisticas.maiorSequencia(diasEstudados)
        val dominios = Estatisticas.dominios(cartoes, agoraMillis)
        val temasFirmes = dominios.count { it.dominio >= 0.58 }
        val temasConstelacao = dominios.count { it.dominio >= 0.80 }
        val recuperados = cartoes.count { it.lapsos > 0 && it.sequenciaAcertos >= 3 }
        val calibracao = cartoes.filter {
            it.revisoes >= 3 && CalibracaoEstudo.declaradas(it) >= 3 &&
                it.confiancaMedia.isFinite() && it.confiancaMedia > 0
        }
        val bemCalibrados = calibracao.count {
            val taxa = it.acertos.toDouble() / it.revisoes
            kotlin.math.abs(it.confiancaMedia / 5.0 - taxa) <= 0.25
        }
        val ativos = cartoes.filter { !it.suspenso }
        val explorados = ativos.count { !it.novo }
        val coberturaPct = if (ativos.isEmpty()) 0
        else explorados * 100 / ativos.size
        val criadosPelaPessoa = cartoes.count { it.criadoPeloUsuario }
        val favoritos = ativos.count { it.favorito }
        val semSanguessuga = if (
            ativos.any { it.revisoes >= 6 } &&
            ativos.none { DiagnosticoEstudo.ehSanguessuga(it) }
        ) 1 else 0
        // Retorno após pausa: houve um buraco de 7+ dias entre dias
        // estudados E a pessoa voltou depois dele. É o fato que mais
        // prova identidade — mais que a sequência perfeita.
        val diasOrdenados = diasEstudados.sorted()
        val voltouAposPausa = if (diasOrdenados.zipWithNext()
                .any { (antes, depois) -> depois - antes >= 8 }
        ) 1 else 0
        val dificeisDominados = cartoes.count {
            Estatisticas.dominado(it) && it.dificuldadeBase >= 4
        }

        fun marco(
            id: String, titulo: String, descricao: String,
            atual: Int, meta: Int, unidade: String,
            categoria: String = "Constância"
        ) = Conquista(
            id, titulo, descricao,
            desbloqueada = atual >= meta,
            progresso = (atual.toDouble() / meta).coerceIn(0.0, 1.0),
            textoProgresso = "$atual de $meta $unidade",
            categoria = categoria
        )

        return listOf(
            marco("primeiro-passo", "Primeiro passo",
                "Responder ao primeiro cartão: começar é a parte difícil.",
                respostas, 1, "resposta"),
            marco("dez-respostas", "Ritmo nascendo",
                "Dez respostas registradas.", respostas, 10, "respostas"),
            marco("cinquenta-respostas", "Constância de verdade",
                "Cinquenta respostas: o hábito já tem corpo.",
                respostas, 50, "respostas"),
            marco("cem-respostas", "Centena do conhecimento",
                "Cem respostas registradas no aparelho, suas para sempre.",
                respostas, 100, "respostas"),
            marco("sequencia-3", "Três dias seguidos",
                "Estudar em três dias consecutivos.", maiorSequencia, 3, "dias"),
            marco("sequencia-7", "Uma semana inteira",
                "Sete dias consecutivos: constância de verdade.", maiorSequencia, 7, "dias"),
            marco("sequencia-30", "Um mês de identidade",
                "Trinta dias consecutivos: não é esforço, é quem você é.",
                maiorSequencia, 30, "dias"),
            marco("primeiro-dominado", "Primeiro domínio",
                "Um cartão com intervalo maduro e sequência viva.",
                dominados, 1, "cartão dominado", "Domínio"),
            marco("dez-dominados", "Dez domínios",
                "Dez cartões dominados.", dominados, 10, "cartões dominados", "Domínio"),
            marco("tema-firme", "Tema firme",
                "Um tema inteiro com domínio sólido.", temasFirmes, 1, "tema", "Domínio"),
            marco("tema-constelacao", "Constelação acesa",
                "Um tema em nível Constelação.", temasConstelacao, 1, "tema", "Domínio"),
            marco("recuperacao", "Quem volta, vence",
                "Recuperar um cartão que já tinha caído em lapso.",
                recuperados, 1, "cartão recuperado", "Domínio"),
            marco("calibracao", "Autoconhecimento afiado",
                "Confiança declarada combinando com o resultado real.",
                bemCalibrados, 5, "cartões calibrados", "Calibração"),
            marco("duzentas-cinquenta-respostas", "Quarto de milhar",
                "Duzentas e cinquenta respostas: o acervo é seu, para sempre.",
                respostas, 250, "respostas"),
            marco("quinhentas-respostas", "Meio milhar de memória",
                "Quinhentas respostas registradas no aparelho.",
                respostas, 500, "respostas"),
            marco("sequencia-14", "Duas semanas de identidade",
                "Quatorze dias consecutivos estudando.",
                maiorSequencia, 14, "dias"),
            marco("sequencia-100", "Cem dias de quem você é",
                "Cem dias consecutivos: identidade provada em fatos.",
                maiorSequencia, 100, "dias"),
            marco("vinte-cinco-dominados", "Constelação pessoal",
                "Vinte e cinco cartões dominados.", dominados, 25,
                "cartões dominados", "Domínio"),
            marco("cinquenta-dominados", "Céu próprio",
                "Cinquenta cartões dominados.", dominados, 50,
                "cartões dominados", "Domínio"),
            marco("tres-temas-firmes", "Três frentes firmes",
                "Três temas com domínio sólido.", temasFirmes, 3,
                "temas firmes", "Domínio"),
            marco("tres-constelacoes", "Três constelações acesas",
                "Três temas em nível Constelação.", temasConstelacao, 3,
                "constelações", "Domínio"),
            marco("cinco-recuperacoes", "Especialista em voltar",
                "Recuperar cinco cartões que já tinham caído em lapso.",
                recuperados, 5, "cartões recuperados", "Domínio"),
            marco("calibracao-fina", "Espelho honesto",
                "Quinze cartões com confiança combinando com o resultado.",
                bemCalibrados, 15, "cartões calibrados", "Calibração"),
            marco("cobertura-80", "Território explorado",
                "Estrear 80% do baralho ativo ao menos uma vez.",
                coberturaPct, 80, "% do baralho", "Domínio"),
            marco("primeiro-cartao-proprio", "Autor do próprio estudo",
                "Criar o primeiro cartão com as suas palavras.",
                criadosPelaPessoa, 1, "cartão criado", "Autoria"),
            marco("dez-cartoes-proprios", "Acervo com a sua cara",
                "Dez cartões criados por você.", criadosPelaPessoa, 10,
                "cartões criados", "Autoria"),
            marco("favoritos-cinco", "Curadoria pessoal",
                "Cinco favoritos marcados: você sabe o que importa.",
                favoritos, 5, "favoritos", "Autoria"),
            marco("baralho-saudavel", "Baralho sem sanguessuga",
                "Nenhum cartão-problema consumindo suas sessões.",
                semSanguessuga, 1, "baralho saudável", "Calibração"),
            marco("mil-respostas", "Mil respostas, um acervo",
                "Mil respostas registradas no aparelho: posse vitalícia " +
                    "do próprio conhecimento, provada em fatos.",
                respostas, 1000, "respostas"),
            marco("cobertura-100", "Território inteiro conhecido",
                "Estrear 100% do baralho ativo ao menos uma vez.",
                coberturaPct, 100, "% do baralho", "Domínio"),
            marco("retorno-apos-pausa", "Quem volta, fica",
                "Voltar a estudar depois de uma pausa de uma semana " +
                    "ou mais: identidade não é perfeição, é retorno.",
                voltouAposPausa, 1, "retorno"),
            marco("tres-dificeis-dominados", "Domínio do difícil",
                "Três cartões de dificuldade alta dominados.",
                dificeisDominados, 3, "cartões difíceis dominados",
                "Domínio"),
            Conquista(
                id = "sequencia-viva",
                titulo = "Sequência viva",
                descricao = "Sua sequência atual de dias — volte amanhã para mantê-la.",
                desbloqueada = sequencia >= 2,
                // Régua única: progresso é fração até desbloquear
                // (2 dias), não até uma semana — marco que mostra
                // 29% já desbloqueado quebra a confiança no placar.
                progresso = (sequencia / 2.0).coerceIn(0.0, 1.0),
                textoProgresso = "$sequencia dia(s) seguidos; $acertos acertos no total"
            )
        )
    }

    /** Próximo marco mais perto de desbloquear — o degrau visível do loop. */
    fun proxima(
        cartoes: List<Flashcard>,
        diasEstudados: Set<Long>,
        agoraMillis: Long
    ): Conquista? = avaliar(cartoes, diasEstudados, agoraMillis)
        .filter { !it.desbloqueada }
        .maxByOrNull { it.progresso }

    /**
     * Conquistas completas, incluindo os marcos da Virada (identidade
     * verificada em dias). Sem decisão registrada, os marcos da Virada
     * aparecem zerados — convite, não cobrança.
     */
    fun avaliarComVirada(
        cartoes: List<Flashcard>,
        diasEstudados: Set<Long>,
        agoraMillis: Long,
        decisao: DecisaoIdentidade?
    ): List<Conquista> {
        val base = avaliar(cartoes, diasEstudados, agoraMillis)
        val verificados = decisao?.diasVerificados?.size ?: 0
        val analise = decisao?.let {
            Virada.analisar(it, diasEstudados, agoraMillis)
        }
        fun marcoVirada(
            id: String, titulo: String, descricao: String,
            atual: Int, meta: Int
        ) = Conquista(
            id = id, titulo = titulo, descricao = descricao,
            desbloqueada = atual >= meta,
            progresso = (atual.toDouble() / meta).coerceIn(0.0, 1.0),
            textoProgresso = "$atual de $meta dias verificados",
            categoria = "Virada"
        )
        return base + listOf(
            marcoVirada("virada-declarada", "Decisão declarada",
                "Registrar quem você é quando estuda.",
                if (decisao != null) 1 else 0, 1),
            marcoVirada("virada-7", "Uma semana de prova",
                "Sete dias verificando a decisão com fatos.",
                verificados, 7),
            marcoVirada("virada-30", "Um mês de identidade",
                "Trinta dias verificados: a frase virou fato.",
                verificados, 30),
            marcoVirada("virada-adesao", "Palavra cumprida",
                "Adesão de 80% desde a decisão, com ao menos 14 dias.",
                if ((analise?.diasDesdeRegistro ?: 0) >= 14 &&
                    (analise?.adesao ?: 0.0) >= 0.80
                ) 1 else 0, 1)
        )
    }

    /** Próximo marco dentro de uma categoria (degrau visível focado). */
    fun proximaNaCategoria(
        cartoes: List<Flashcard>,
        diasEstudados: Set<Long>,
        agoraMillis: Long,
        categoria: String
    ): Conquista? = avaliar(cartoes, diasEstudados, agoraMillis)
        .filter { !it.desbloqueada && it.categoria == categoria }
        .maxByOrNull { it.progresso }
}
