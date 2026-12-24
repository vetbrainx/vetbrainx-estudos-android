package com.vetbrainx.estudos.di

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.room.Room
import com.vetbrainx.estudos.data.local.MIGRATION_1_2
import com.vetbrainx.estudos.data.local.MIGRATION_2_3
import com.vetbrainx.estudos.data.local.MIGRATION_3_4
import com.vetbrainx.estudos.data.local.ProgressoLegadoPrefs
import com.vetbrainx.estudos.data.local.TransacaoBancoRoom
import com.vetbrainx.estudos.data.local.VetBrainXDatabase
import com.vetbrainx.estudos.data.repository.CartoesRepositoryImpl
import com.vetbrainx.estudos.domain.comum.Relogio
import com.vetbrainx.estudos.domain.repository.CartoesRepository
import com.vetbrainx.estudos.domain.usecase.ExportarDadosUseCase
import com.vetbrainx.estudos.domain.usecase.ObservarCartoesUseCase
import com.vetbrainx.estudos.domain.usecase.ObservarPlanoUseCase
import com.vetbrainx.estudos.domain.usecase.ReiniciarProgressoUseCase
import com.vetbrainx.estudos.domain.usecase.ResponderCartaoUseCase
import com.vetbrainx.estudos.domain.usecase.SalvarPlanoUseCase
import com.vetbrainx.estudos.ui.estudos.EstudosViewModel

/**
 * Injeção de dependência manual, explícita e sem framework.
 *
 * Para um app deste tamanho, Hilt/Koin custariam mais (tempo de build,
 * magia, curva) do que entregam. Aqui o grafo inteiro cabe numa tela:
 * banco -> DAOs -> repositório -> casos de uso -> ViewModel.
 * Tudo preguiçoso (lazy) e com escopo de processo: um banco só.
 */
class AppContainer(context: Context) {

    // applicationContext: o container vive o processo inteiro e nunca
    // segura Activity (vazamento clássico de DI manual).
    private val contextoApp: Context =
        requireNotNull(context.applicationContext) {
            "contexto sem applicationContext"
        }

    val banco: VetBrainXDatabase by lazy {
        Room.databaseBuilder(
            contextoApp,
            VetBrainXDatabase::class.java,
            VetBrainXDatabase.NOME
        )
            // Sem fallback destrutivo: migração é sempre explícita
            // (ver política em VetBrainXDatabase e Migracoes.kt).
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()
    }

    val repositorio: CartoesRepository by lazy {
        CartoesRepositoryImpl(
            cartaoDao = banco.cartaoDao(),
            planoDao = banco.planoDao(),
            notaDao = banco.notaDao(),
            viradaDao = banco.viradaDao(),
            metadadoDao = banco.metadadoDao(),
            revisaoDao = banco.revisaoDao(),
            progressoLegado = ProgressoLegadoPrefs(contextoApp),
            // Transação real do Room: semeadura/importação/Virada
            // gravam tudo ou nada (ver TransacaoBanco).
            transacao = TransacaoBancoRoom(banco)
        )
    }

    val relogio: Relogio = Relogio.SISTEMA

    /** Fábrica do ViewModel principal, com SavedStateHandle de verdade. */
    val estudosViewModelFactory: ViewModelProvider.Factory =
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(
                modelClass: Class<T>,
                extras: CreationExtras
            ): T {
                require(modelClass.isAssignableFrom(EstudosViewModel::class.java)) {
                    "Fábrica só cria EstudosViewModel: $modelClass"
                }
                return EstudosViewModel(
                    inicializar = { repositorio.inicializar() },
                    observarCartoes = ObservarCartoesUseCase(repositorio),
                    observarPlano = ObservarPlanoUseCase(repositorio),
                    responderCartao = ResponderCartaoUseCase(repositorio),
                    reiniciarProgresso = ReiniciarProgressoUseCase(repositorio),
                    salvarPlano = SalvarPlanoUseCase(repositorio),
                    exportarDados = ExportarDadosUseCase(),
                    relogio = relogio,
                    savedStateHandle = extras.createSavedStateHandle(),
                    repositorio = repositorio
                ) as T
            }
        }
}
