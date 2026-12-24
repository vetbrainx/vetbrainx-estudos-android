# Regras R8/ProGuard do app.
# Room e Compose já trazem regras de consumidor; aqui só o que é nosso.
# As entidades do Room são acessadas pelo código gerado — manter nomes
# evita surpresas em migrações e em leitura de esquema.
-keep class com.vetbrainx.estudos.data.local.** { *; }
# Nomes de enum são gravados no banco (dias da semana do plano) e no
# SavedStateHandle (rota): renomear quebraria dados já salvos.
-keepclassmembers enum com.vetbrainx.estudos.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
