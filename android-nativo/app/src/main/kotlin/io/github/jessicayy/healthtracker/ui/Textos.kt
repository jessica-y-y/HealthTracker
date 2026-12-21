package io.github.jessicayy.healthtracker.ui

/** Textos que têm efeito de consentimento. Ao mudar, atualize VERSAO_CONSENTIMENTO. */
object Textos {
    const val O_QUE_E =
        "Um diário de bem-estar para registrar alimentação, água e sono. Os registros ficam " +
            "cifrados neste aparelho e só saem dele quando você mandar."

    const val O_QUE_NAO_E =
        "O aplicativo não faz diagnóstico, não indica tratamento e não substitui consulta com profissional de saúde."

    val SITUACOES_FORA_DO_PUBLICO = listOf(
        "Tenho menos de 18 anos",
        "Estou em gestação ou amamentando",
        "Tenho doença dos rins, do coração ou do fígado, ou diabetes",
        "Tenho ou já tive transtorno alimentar",
        "Fiz cirurgia bariátrica",
        "Um profissional definiu uma dieta ou um limite de líquidos para mim",
    )

    val PRIVACIDADE = listOf(
        "O que é guardado" to
            "Faixa etária, sexo para escolha da referência, peso (se você informar), registros de alimentação, " +
            "água e sono, avisos gerados e o histórico de consentimentos e compartilhamentos.",
        "Para que serve" to
            "Mostrar o seu histórico e comparar a sua média de 7 dias com valores públicos de referência.",
        "Onde fica" to
            "Somente neste aparelho, em um banco cifrado. Não existe servidor do HealthTracker, e quem " +
            "desenvolve o aplicativo não tem acesso aos seus dados.",
        "Health Connect" to
            "Se você autorizar, o aplicativo lê sono, hidratação e nutrição dos últimos 30 dias. Ele nunca grava, " +
            "e esses dados não são usados para publicidade nem repassados a terceiros.",
        "O que pode sair do aparelho" to
            "O número do código de barras, quando você consulta um produto na Open Food Facts. O backup, já " +
            "cifrado com a sua senha, se você ativar. E o arquivo que você mesma ou você mesmo gerar e enviar.",
        "Seus direitos" to
            "Você pode exportar, corrigir apagando e registrando de novo, retirar autorizações e apagar tudo em " +
            "Ajustes, a qualquer momento.",
    )

    const val CONSENTIMENTO =
        "Concordo que o HealthTracker guarde e use meus registros de saúde neste aparelho, para as finalidades descritas acima."

    const val AVISO_SENHA =
        "Só você sabe esta senha. Ela não pode ser recuperada por ninguém: perder a senha significa perder o backup."

    const val AVISO_BLOQUEIO =
        "Seus dados dependem do bloqueio de tela deste aparelho. Se você remover o PIN, a senha ou o padrão, " +
            "o Android descarta a chave e os registros locais não abrem mais. Faça um backup antes."
}
