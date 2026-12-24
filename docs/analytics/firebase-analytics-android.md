# Firebase Analytics no Android

O Firebase mede o funil agregado do LagCheck Android. Ele não participa do Check e não recebe IP, SSID, BSSID, MAC, localização, endereço do destino, identificador de hardware ou amostras de rede.

## Eventos

| Evento | Quando dispara | Parâmetros |
| --- | --- | --- |
| `screen_view` | Ao exibir uma tela acompanhada, inclusive telas do fluxo de Check. | `screen_name` |
| `navigation_tab_selected` | Ao selecionar uma aba de navegação. | `tab_name` |
| `game_selected` | Ao selecionar um jogo. | `game_id` |
| `game_search_started` | Ao iniciar uma sessão de busca por jogos, com o tamanho da consulta aparado. | `query_length` |
| `favorite_changed` | Ao alterar o estado de favorito de um jogo. | `game_id`, `is_favorite` |
| `history_filter_changed` | Ao alterar filtro do Histórico. | `filter_type`, `filter_value` |
| `history_group_toggled` | Ao expandir ou recolher um grupo de jogo no Histórico. | `game_id`, `is_expanded` |
| `history_check_opened` | Ao abrir um Check salvo no Histórico. | `game_id`, `game_platform`, `result_class` |
| `history_cleared` | Ao confirmar a limpeza do Histórico. | `entry_count` |
| `language_changed` | Ao mudar o idioma do app. | `language_code` |
| `reference_region_changed` | Ao mudar a região de referência, incluindo retorno ao modo automático. | `region_id` |
| `pre_match_reminder_changed` | Ao ativar, desativar, mudar horário ou negar permissão do lembrete. | `action`, `game_id` |
| `pre_match_reminder_triggered` | Quando o lembrete local dispara. | `game_id` |
| `review_prompt_requested` | Quando o app solicita uma avaliação da loja. | — |
| `review_prompt_launched` | Quando o fluxo de avaliação é apresentado. | — |
| `widget_opened` | Ao abrir o app pelo widget. | — |
| `widget_check_started` | Quando o widget inicia um Check para o jogo escolhido. | `game_id`, `game_platform` |
| `mobile_data_consent_shown` | Quando o Check apresenta o aviso de uso de dados móveis. | `game_id`, `game_platform` |
| `mobile_data_consent_action` | Ao aceitar ou recusar o aviso de dados móveis. | `game_id`, `game_platform`, `action` |
| `check_setup_inconclusive` | Quando a configuração do Check não permite iniciar uma medição válida. | `game_id`, `game_platform`, `reason`, `entry_origin` |
| `lagcheck_started` | Quando começa a medição UDP. | `game_id`, `game_platform`, `network_type`, `region_id`, `test_mode`, `entry_origin`, `region_selection` |
| `lagcheck_completed` | Ao concluir a medição com resultado válido. | `game_id`, `game_platform`, `network_type`, `region_id`, `result_class`, `duration_seconds`, `region_selection` |
| `lagcheck_inconclusive` | Ao encerrar sem dados suficientes para um resultado. | `game_id`, `game_platform`, `network_type`, `region_id`, `inconclusive_reason`, `region_selection` |
| `lagcheck_cancelled` | Ao cancelar uma medição iniciada. | `game_id`, `game_platform`, `network_type`, `region_id`, `cancellation_reason`, `cancellation_stage`, `region_selection` |
| `result_viewed` | Ao exibir o resultado do Check. | `game_id`, `game_platform`, `result_class` |
| `details_viewed` | Ao abrir os detalhes técnicos do resultado. | `game_id`, `game_platform`, `result_class` |
| `recommendations_viewed` | Ao exibir recomendações disponíveis nos detalhes. | `game_id`, `game_platform`, `recommendation_count` |
| `result_shared` | Ao acionar compartilhamento do resultado; registra a tentativa, pois o seletor do Android não confirma publicação no app de destino. | `game_id`, `game_platform`, `share_channel`, `share_attempt_id`, `share_origin`, `share_channel_group` |
| `share_flow` | No toque (`opened`) e no desfecho (`finished`) de redes, PDF do resultado, prévia do cartão, duelo (Decisão 198). | `game_id`, `game_platform`, `share_channel`, `share_attempt_id`, `share_origin`, `share_channel_group`, `share_stage`, `share_status` |
| `retest_started` | Ao iniciar nova tentativa a partir de um resultado. | `game_id`, `game_platform` |

`cancellation_stage` identifica a etapa (`consent`, `preread`, `rest`, `load` ou `unknown`). Valores numéricos são limitados a zero ou mais.


No Android, o seletor não informa o desfecho: só há `finished` para cópia, falha e cancelamento do vídeo. Sem `finished`, o desfecho é não observado.

## Propriedades de usuário

| Propriedade | Valores e detecção |
| --- | --- |
| `app_platform` | Valor fixo `android`. |
| `install_source` | `google_play` quando `PackageManager.getInstallSourceInfo` identifica `com.android.vending`; `direct_apk` para outras origens ou origem ausente; `unknown` se a consulta falhar. |
| `environment` | Variante do build (`testing` ou `production`), definida na configuração do app. |

`first_open`, `session_start` e outros eventos automáticos pertencem ao SDK. O app não os reproduz. O Check só emite `lagcheck_started` quando a medição UDP vai começar e só emite um desfecho: concluído, inconclusivo ou cancelado.

## Variants e configuração

O arquivo versionado em `android/app/src/release/google-services.json` pertence ao projeto Firebase próprio `lagcheck-analytics` e ao pacote `com.lagcheck.app`. O LagCheck Android tem fluxo e propriedade GA4 próprios; ele não divide números nem projeto com o SignallQ.

O ambiente de análise nasce no AAB, não é deduzido pelo painel nem pelo Play Console:

- `validationRelease` envia `environment = testing` e é o único pacote para teste interno ou fechado;
- `productionRelease` envia `environment = production` e é o único pacote para a faixa de produção;
- qualquer Debug mantém a coleta desligada.

A dimensão de usuário `environment` precisa estar cadastrada uma vez na propriedade GA4. O painel mostra produção por padrão e não mistura o AAB de teste com o publicado. Não promova um AAB `validationRelease` para produção: gere o `productionRelease` com versão e build próprios.

O Debug mantém `com.lagcheck.app.debug`, compila sem cadastro Firebase e fica com coleta desligada. O Gradle pula `processDebugGoogleServices`; não copie o JSON de produção para o Debug nem remova o sufixo `.debug`.

Para validar o DebugView sem segundo cadastro, instale o **Release** distribuído no teste interno e, num aparelho de teste que não esteja excluído da coleta, rode:

```sh
adb shell setprop debug.firebase.analytics.app com.lagcheck.app
adb shell am force-stop com.lagcheck.app
```

Abra o app, execute o caminho desejado e confira o Firebase Console → Analytics → DebugView. Antes, ative no GA4 o filtro de tráfego de desenvolvedor. Ao terminar, desligue o modo:

```sh
adb shell setprop debug.firebase.analytics.app .none.
adb shell am force-stop com.lagcheck.app
```

O DebugView não é prova de produção, e este repositório ainda não tem evidência dele em aparelho físico.

## Excluir a instalação do proprietário

Em Ajustes, desligue **Compartilhar dados de uso**. A escolha fica só naquele aparelho, persiste após reiniciar e bloqueia os eventos automáticos e os eventos de produto antes que o app libere a coleta na próxima abertura. Para voltar a participar, ligue a chave manualmente no mesmo lugar.

Não há deep link, parâmetro externo ou login capaz de reativar a coleta. Essa escolha não controla AdMob: anúncios e UMP continuam com o próprio consentimento. A primeira instalação ainda pode registrar dados somente se a pessoa mantiver a chave ligada; desligar depois não apaga eventos já aceitos pelo Firebase.

## Console, privacidade e distribuição

No GA4, registre `environment` como dimensão de usuário e `game_id`, `game_platform`, `network_type`, `region_id`, `result_class`, `inconclusive_reason`, `cancellation_reason`, `cancellation_stage`, `share_channel`, `entry_origin`, `region_selection`, `share_origin`, `share_channel_group`, `share_stage` e `share_status` como dimensões personalizadas. Registre `duration_seconds` e `recommendation_count` como métricas. A partir disso, os relatórios do GA4 mostram ativação, repetição e retenção D1/D7/D30 sem dashboard próprio.

Antes de publicar outro AAB, confira o binário real contra a Segurança de Dados da Play, a política em `~/Projetos/web/landings/sites/lagcheck/` e a declaração do AdMob. Firebase Analytics não habilita personalização de anúncios nesta integração: a coleta de Advertising ID e o sinal padrão de personalização estão desligados. A obrigação de consentimento por região precisa ser revisada com a política publicada e a configuração final do GA4/AdMob; o UMP existente segue sendo o gate dos anúncios, não do Firebase.

## Checklist do teste interno

1. Gere o AAB de teste: `./gradlew :app:bundleValidationRelease`; para produção, use `./gradlew :app:bundleProductionRelease`.
2. Instale ou envie somente após revisar o package `com.lagcheck.app` e a declaração de dados.
3. Em aparelho físico, valide seleção, início real, conclusão, inconclusivo, interrupção por segundo plano/troca de rede, cancelamento e reteste.
4. Confirme no DebugView cada evento e os parâmetros, com o filtro de desenvolvedor ativo.
5. Desligue a coleta em uma instalação do proprietário, encerre e abra o app; confirme que não surgem novos eventos desse aparelho.
