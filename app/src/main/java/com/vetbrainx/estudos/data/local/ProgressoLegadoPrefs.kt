package com.vetbrainx.estudos.data.local

import android.content.Context

/**
 * Lê o formato antigo ("progresso_estudos", chaves por id) uma única
 * vez, na migração para o Room. Depois de importado, é limpo.
 *
 * É o ÚNICO leitor restante desse formato (a antiga classe de escrita
 * foi removida: nada mais grava aqui). A leitura é tolerante de
 * propósito: valor com tipo trocado ou chave estranha — resíduo de
 * versão antiga, restauração parcial — é ignorado item a item, nunca
 * derruba a primeira abertura depois do upgrade.
 */
class ProgressoLegadoPrefs(context: Context) : FonteProgressoLegado {

    private val prefs = context.applicationContext
        .getSharedPreferences(NOME, Context.MODE_PRIVATE)

    override fun ler(): Map<Int, ProgressoLegado> {
        // Fotografia única: ler chave a chave com getInt/getLong
        // lançaria ClassCastException se algum valor tivesse tipo
        // trocado; aqui o tipo errado só descarta aquele campo.
        val tudo: Map<String, *> = prefs.all
        val resultado = mutableMapOf<Int, ProgressoLegado>()
        for (chave in tudo.keys) {
            if (!chave.startsWith(PREFIXO_INTERVALO)) continue
            val id = chave.removePrefix(PREFIXO_INTERVALO).toIntOrNull()
                ?.takeIf { it > 0 } ?: continue
            resultado[id] = ProgressoLegado(
                intervaloDias = inteiro(tudo["intervalo_$id"]),
                proximaRevisaoMillis = longo(tudo["proxima_$id"]),
                acertos = inteiro(tudo["acertos_$id"]),
                erros = inteiro(tudo["erros_$id"])
            )
        }
        return resultado
    }

    override fun limpar() {
        prefs.edit().clear().apply()
    }

    private fun inteiro(valor: Any?): Int = (valor as? Number)?.toInt() ?: 0

    private fun longo(valor: Any?): Long = (valor as? Number)?.toLong() ?: 0L

    companion object {
        const val NOME = "progresso_estudos"
        private const val PREFIXO_INTERVALO = "intervalo_"
    }
}
