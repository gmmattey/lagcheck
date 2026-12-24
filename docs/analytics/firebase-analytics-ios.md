# Firebase Analytics no iOS

O Firebase registra o funil agregado do LagCheck. Ele não participa da medição, não recebe rota, IP, SSID, BSSID, amostras UDP, endereço de servidor, conta, IDFA ou identificador de hardware.

## Eventos

| Evento | Quando dispara | Parâmetros |
| --- | --- | --- |
| `screen_view` | Ao exibir uma tela acompanhada, inclusive telas do fluxo de Check. | `screen_name` |
| `navigation_tab_selected` | Ao selecionar uma aba de navegação. | `tab_name` |
| `game_selected` | Ao selecionar um jogo. | `game_id` |
| `game_search_started` | Ao iniciar uma sessão de busca por jogos. | `query_length` |
| `favorite_changed` | Ao alterar o estado de favorito de um jogo. | `game_id`, `is_favorite` |
| `history_filter_changed` | Ao alterar filtro do Histórico. | `filter_type`, `filter_value` |
| `history_group_toggled` | Ao expandir ou recolher um grupo de jogo no Histórico. | `game_id`, `is_expanded` |
| `history_check_opened` | Ao abrir um Check salvo no Histórico. | `game_id`, `game_platform`, `result_class` |
| `history_cleared` | Ao confirmar a limpeza do Histórico. | `entry_count` |
| `language_changed` | Ao mudar o idioma do app. | `language_code` |
| `reference_region_changed` | Ao mudar a região de referência. | `region_id` |
| `pre_match_reminder_changed` | Ao ativar, desativar ou mudar horário do lembrete. | `action`, `game_id` |
| `pre_match_reminder_triggered` | Quando o lembrete local dispara. | `game_id` |
| `review_prompt_requested` | Quando o app solicita uma avaliação da loja. | — |
| `review_prompt_launched` | Quando o fluxo de avaliação é apresentado. | — |
| `mobile_data_consent_shown` | Quando o Check apresenta o aviso de uso de dados móveis. | `game_id`, `game_platform` |
| `mobile_data_consent_action` | Ao aceitar ou recusar o aviso de dados móveis. | `game_id`, `game_platform`, `action` |
| `check_setup_inconclusive` | Quando a configuração do Check não permite iniciar uma medição válida. | `game_id`, `game_platform`, `reason`, `entry_origin` |
| `platform_selected` | Definido no contrato do evento; não há chamada de disparo nos pontos de UI listados. | `game_platform` |
| `lagcheck_started` | Quando começa a medição UDP. | `game_id`, `game_platform`, `network_type`, `region_id`, `test_mode`, `entry_origin`, `region_selection` |
| `lagcheck_completed` | Ao concluir a medição com resultado válido. | `game_id`, `game_platform`, `network_type`, `region_id`, `result_class`, `duration_seconds`, `region_selection` |
| `lagcheck_inconclusive` | Ao encerrar sem dados suficientes para um resultado. | `game_id`, `game_platform`, `network_type`, `region_id`, `inconclusive_reason`, `region_selection` |
| `lagcheck_cancelled` | Ao cancelar uma medição iniciada. | `game_id`, `game_platform`, `network_type`, `region_id`, `cancellation_reason`, `cancellation_stage`, `region_selection` |
| `result_viewed` | Ao exibir o resultado do Check. | `game_id`, `game_platform`, `result_class` |
| `retest_started` | Ao iniciar nova tentativa a partir de um resultado. | `game_id`, `game_platform` |
| `details_viewed` | Ao abrir os detalhes técnicos do resultado. | `game_id`, `game_platform` |
| `recommendations_viewed` | Ao exibir recomendações disponíveis nos detalhes. | `game_id`, `game_platform`, `recommendation_count` |
| `result_shared` | Ao acionar compartilhamento do resultado ou exportação de PDF; registra a tentativa, pois `UIActivityViewController` não confirma a conclusão externa. | `game_id`, `game_platform`, `share_channel`, `share_attempt_id`, `share_origin`, `share_channel_group` |
| `share_flow` | No toque (`opened`) e no desfecho (`finished`) de redes, PDF do resultado, prévia do cartão, duelo, PDF do Diagnóstico, convite de duelo (Decisão 198). | `game_id`, `game_platform`, `share_channel`, `share_attempt_id`, `share_origin`, `share_channel_group`, `share_stage`, `share_status` |

Nos eventos de jogo, o Firebase recebe `game_platform`. `cancellation_stage` informa `consent`, `preread`, `rest`, `load` ou `unknown`. O evento `app_open` é declarado no contrato, mas o adaptador Firebase o descarta; não é enviado.


`share_status` só registra `completed`, `cancelled` ou `failed` quando o sistema informa; o resto é `not_observed`. `completed` não comprova publicação.

## Propriedades de usuário

| Propriedade | Valores e detecção |
| --- | --- |
| `app_platform` | Valor fixo `ios`. |
| `distribution_channel` | `testflight` quando `Bundle.main.appStoreReceiptURL` termina em `sandboxReceipt`; nos demais casos, `app_store`. |

`first_open`, `session_start` e os demais eventos automáticos são do SDK. O app não duplica esses eventos. Cada sessão de diagnóstico já protege o desfecho com uma trava: concluído, inconclusivo ou cancelado sai uma única vez.

## Debug e testes

No Debug, a coleta começa desligada. Para validar um aparelho no DebugView, inclua estes argumentos no esquema **Nolaggy**:

```
-lagcheck-firebase-debug
-FIRDebugEnabled
```

Abra **Firebase Console → Analytics → DebugView** e execute seleção de jogo, início, conclusão, inconclusivo, cancelamento, resultado e reteste. Ao terminar, remova `-lagcheck-firebase-debug` e inicie uma vez com `-FIRDebugDisabled`.

No GA4, crie e ative o filtro de dados de tráfego de desenvolvedor antes de validar. DebugView mostra o dispositivo quase em tempo real, mas o filtro é o que impede o tráfego de desenvolvimento de aparecer nos relatórios e nas exportações. Testes unitários e de interface também ficam fora: a coleta é bloqueada por argumento de fixture ou ambiente XCTest.

## Excluir a instalação do proprietário

No aparelho publicado, abra uma vez:

```
lagcheck://internal/analytics?collection=off
```

A preferência fica somente no `UserDefaults` desse aparelho e bloqueia Firebase e Worker, inclusive após reiniciar. Para reativar a mesma instalação, abra:

```
lagcheck://internal/analytics?collection=on
```

O Firebase é configurado com coleta inicialmente desligada e recebe a preferência imediatamente na inicialização. Ainda assim, se a exclusão for acionada pela primeira vez depois de o app já ter sido aberto, nenhum SDK consegue desfazer qualquer evento que tenha saído antes dessa ação. Para uma prova local sem essa janela, inicie pelo Xcode com `-lagcheck-analytics-disabled` já configurado.

## Configuração manual no Firebase e na loja

No Firebase/GA4, registre como dimensões personalizadas os parâmetros `game_id`, `game_platform`, `network_type`, `region_id`, `result_class`, `inconclusive_reason`, `cancellation_reason`, `cancellation_stage`, `share_channel`, `entry_origin`, `region_selection`, `share_origin`, `share_channel_group`, `share_stage` e `share_status`; registre `duration_seconds` e `recommendation_count` como métricas. Isso permite montar aquisição, ativação, conclusão, desfechos e repetição sem dashboard próprio. D1, D7 e D30 vêm dos relatórios de retenção do GA4 quando houver volume.

Antes de enviar um archive, confronte o binário com a App Privacy no App Store Connect e com a política em `~/Projetos/web/landings/sites/lagcheck/`: Firebase Analytics adiciona coleta de dados de uso e identificadores conforme o SDK efetivamente distribuído. Mantenha o campo de rastreamento como não usado se não houver rastreamento entre apps/sites, e não declare ATT por causa do Analytics sozinho. UMP continua sendo o gate de consentimento dos anúncios; esta integração não altera AdMob, UMP ou os seus pedidos de anúncio.
