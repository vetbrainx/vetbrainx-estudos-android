package com.vetbrainx.estudos.domain.exportacao

/**
 * Leitor JSON mínimo, nosso, sem biblioteca: o suficiente para
 * importar de volta a exportação livre e listas simples de cartões.
 * Estrito onde importa (estrutura, aspas, vírgulas), com limite de
 * profundidade para arquivo hostil não derrubar o app. Erro vira
 * [IllegalArgumentException] com a posição aproximada.
 */
internal sealed interface JsonValor {
    data class Objeto(val campos: Map<String, JsonValor>) : JsonValor
    data class Lista(val itens: List<JsonValor>) : JsonValor
    data class Texto(val valor: String) : JsonValor
    data class Numero(val valor: Double) : JsonValor
    data class Booleano(val valor: Boolean) : JsonValor
    data object Nulo : JsonValor
}

internal object JsonMinimo {

    private const val PROFUNDIDADE_MAXIMA = 64

    fun analisar(texto: String): JsonValor {
        val leitor = Leitor(texto)
        leitor.pularEspacos()
        val valor = leitor.lerValor(0)
        leitor.pularEspacos()
        if (!leitor.noFim()) leitor.falhar("conteúdo depois do fim do JSON")
        return valor
    }

    private class Leitor(private val texto: String) {
        private var pos = 0

        fun noFim(): Boolean = pos >= texto.length

        fun falhar(motivo: String): Nothing =
            throw IllegalArgumentException(
                "JSON inválido ($motivo, perto da posição $pos)."
            )

        fun pularEspacos() {
            while (pos < texto.length && texto[pos] in " \t\n\r") pos++
        }

        private fun espiar(): Char =
            if (pos < texto.length) texto[pos] else falhar("fim inesperado")

        private fun esperar(caractere: Char) {
            if (espiar() != caractere) falhar("esperava '$caractere'")
            pos++
        }

        fun lerValor(profundidade: Int): JsonValor {
            if (profundidade > PROFUNDIDADE_MAXIMA) {
                falhar("aninhamento fundo demais")
            }
            return when (espiar()) {
                '{' -> lerObjeto(profundidade)
                '[' -> lerLista(profundidade)
                '"' -> JsonValor.Texto(lerTexto())
                't' -> { lerLiteral("true"); JsonValor.Booleano(true) }
                'f' -> { lerLiteral("false"); JsonValor.Booleano(false) }
                'n' -> { lerLiteral("null"); JsonValor.Nulo }
                else -> lerNumero()
            }
        }

        private fun lerLiteral(literal: String) {
            if (!texto.startsWith(literal, pos)) falhar("literal inválido")
            pos += literal.length
        }

        private fun lerObjeto(profundidade: Int): JsonValor.Objeto {
            esperar('{')
            val campos = LinkedHashMap<String, JsonValor>()
            pularEspacos()
            if (espiar() == '}') {
                pos++
                return JsonValor.Objeto(campos)
            }
            while (true) {
                pularEspacos()
                if (espiar() != '"') falhar("chave de objeto sem aspas")
                val chave = lerTexto()
                pularEspacos()
                esperar(':')
                pularEspacos()
                campos[chave] = lerValor(profundidade + 1)
                pularEspacos()
                when (espiar()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return JsonValor.Objeto(campos)
                    }
                    else -> falhar("esperava ',' ou '}'")
                }
            }
        }

        private fun lerLista(profundidade: Int): JsonValor.Lista {
            esperar('[')
            val itens = mutableListOf<JsonValor>()
            pularEspacos()
            if (espiar() == ']') {
                pos++
                return JsonValor.Lista(itens)
            }
            while (true) {
                pularEspacos()
                itens.add(lerValor(profundidade + 1))
                pularEspacos()
                when (espiar()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return JsonValor.Lista(itens)
                    }
                    else -> falhar("esperava ',' ou ']'")
                }
            }
        }

        private fun lerTexto(): String {
            esperar('"')
            val sb = StringBuilder()
            while (true) {
                if (pos >= texto.length) falhar("texto sem fechar aspas")
                val c = texto[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> sb.append(lerEscape())
                    else -> {
                        // Controle cru dentro de texto é JSON inválido
                        // (deve vir escapado); aceitar esconderia arquivo
                        // quebrado e divergiria de qualquer outro leitor.
                        if (c < ' ') falhar("controle sem escape em texto")
                        sb.append(c)
                    }
                }
            }
        }

        private fun lerEscape(): String {
            if (pos >= texto.length) falhar("escape incompleto")
            return when (val c = texto[pos++]) {
                '"' -> "\""
                '\\' -> "\\"
                '/' -> "/"
                'b' -> "\b"
                'f' -> "\u000C"
                'n' -> "\n"
                'r' -> "\r"
                't' -> "\t"
                'u' -> lerUnicode()
                else -> falhar("escape desconhecido '\\$c'")
            }
        }

        private fun lerUnicode(): String {
            val primeiro = lerHex4()
            // Par substituto (emoji etc.): \uD83D\uDE00 vira um caractere só.
            if (primeiro in 0xD800..0xDBFF &&
                pos + 1 < texto.length &&
                texto[pos] == '\\' && texto[pos + 1] == 'u'
            ) {
                val salva = pos
                pos += 2
                val segundo = runCatching { lerHex4() }.getOrNull()
                if (segundo != null && segundo in 0xDC00..0xDFFF) {
                    val codigo = 0x10000 +
                        ((primeiro - 0xD800) shl 10) + (segundo - 0xDC00)
                    return String(Character.toChars(codigo))
                }
                pos = salva
            }
            return primeiro.toChar().toString()
        }

        private fun lerHex4(): Int {
            if (pos + 4 > texto.length) falhar("\\u incompleto")
            val hex = texto.substring(pos, pos + 4)
            val valor = hex.toIntOrNull(16) ?: falhar("\\u inválido")
            pos += 4
            return valor
        }

        /**
         * Número na gramática do JSON: -?(0|[1-9]\d*)(\.\d+)?([eE][+-]?\d+)?
         * "01", "1.", "1e" e "-" são inválidos — leitor leniente aqui
         * aceitaria arquivo que nenhum outro leitor aceita.
         */
        private fun lerNumero(): JsonValor.Numero {
            val inicio = pos
            if (pos < texto.length && texto[pos] == '-') pos++
            when {
                pos < texto.length && texto[pos] == '0' -> pos++
                pos < texto.length && texto[pos] in '1'..'9' -> {
                    while (pos < texto.length && texto[pos].isDigit()) pos++
                }
                else -> falhar("número inválido")
            }
            if (pos < texto.length && texto[pos] == '.') {
                pos++
                if (pos >= texto.length || !texto[pos].isDigit()) {
                    falhar("número inválido: fração sem dígito")
                }
                while (pos < texto.length && texto[pos].isDigit()) pos++
            }
            if (pos < texto.length && texto[pos] in "eE") {
                pos++
                if (pos < texto.length && texto[pos] in "+-") pos++
                if (pos >= texto.length || !texto[pos].isDigit()) {
                    falhar("número inválido: expoente sem dígito")
                }
                while (pos < texto.length && texto[pos].isDigit()) pos++
            }
            val bruto = texto.substring(inicio, pos)
            val valor = bruto.toDoubleOrNull() ?: falhar("número inválido")
            if (!valor.isFinite()) falhar("número fora do alcance")
            return JsonValor.Numero(valor)
        }
    }
}
