# Fôlego — Alívio térmico e fluidez real para Android

Aplicativo Android nativo desenvolvido para monitorar a temperatura real, diagnosticar gargalos de CPU/RAM/Swap (ZRAM), conter apps abusivos em segundo plano e executar otimizações genuínas do próprio Android — sem root e sem promessas falsas.

## Diagnóstico manual (2.2)

- Salve medições locais de bateria, temperatura, RAM e espaço, explore gráficos por toque e consulte ou apague o histórico. Uma estimativa térmica pode aparecer com amostras recentes e aquecimento suficiente. Quando houver dados suficientes, consulte a projeção aproximada de espaço livre. A comparação entre duas leituras não comprova a causa de uma variação.
- Observe a validação da conexão durante oito segundos sob demanda e consulte o consumo de rede por aplicativo nas últimas 24 horas quando o acesso de uso estiver liberado. O Android pode apresentar atraso e limitar os dados ao perfil atual.
- Com Shizuku, consulte as estimativas de bateria por aplicativo e as métricas dos processos do Termux quando o sistema fornecer os dados em formato compatível. O resultado não contém argumentos dos comandos e não altera processos.
- Analise arquivos grandes e duplicados na pasta escolhida. A leitura é limitada a 1.000 arquivos listados e 200 MB de candidatos a duplicados. Nenhum arquivo é apagado.
- Adicione o widget à tela inicial e toque em Atualizar leitura para renovar os dados. O widget não possui atualização periódica configurada.

A disponibilidade de sensores, estatísticas de bateria, CPU e acesso a processos depende da versão do Android, do fabricante, do perfil e das permissões. Ausência de dados é apresentada como indisponibilidade. Não há garantia de redução de temperatura, consumo ou travamentos.

## Recursos existentes
- **Medidor térmico e Swap/ZRAM em tempo real:** temperatura da bateria (°C), tendência (°C/min), nível, origem de carga, tensão, corrente instantânea (mA), uso de RAM, Swap/ZRAM e pressão de memória (PSI).
- **Raio-X de vilões:** mede CPU% e RAM (MB) reais por aplicativo via Shizuku, permitindo conter ou restaurar com 1 toque.
- **Contenção persistente e reversível:** usa `App Standby Bucket restricted` e `AppOps RUN_ANY_IN_BACKGROUND ignore` (em vez de ficar matando apps à toa), salvando o estado anterior para restauração individual ou total.
- **Motor térmico escalonado (3 níveis + auto-reversão):** reage automaticamente ao aquecimento (contenção silenciosa → economia e redução de brilho → alerta crítico e limite de 60 Hz) e restaura os ajustes salvos quando o aparelho esfria.
- **Otimização inteligente em 1 clique (`Dar fôlego agora`):** analisa vilões reais e pressão de Swap/ZRAM antes de agir, limpa cache global (`pm trim-caches`) sem apagar dados pessoais e ajusta fluidez das animações (`0.5x`, `0x` ou `1.0x`).
- **Diagnóstico avançado (aba Saúde):** throttling térmico, zonas térmicas (`dumpsys thermalservice`) e wakelocks ativos (`dumpsys power`).
- **Atalho na barra de notificações (Quick Settings Tile)** e **monitoramento adaptativo** (20s com tela ligada / 60s com tela desligada).
- **Lista de proteção editável:** WhatsApp, bancos, alarme, teclado, discador e launcher já são protegidos automaticamente.

## Modo Turbo (Shizuku — sem root)
O Android impede que apps comuns leiam métricas profundas ou contenham outros apps. O Fôlego já mostra temperatura, RAM, Swap/ZRAM e armazenamento no modo padrão e, ao conectar com o **Shizuku** (via Depuração sem fio nativa do Android 11+, sem root e sem PC), destrava todas as funções avançadas em 1 clique.

## Compilação
O APK pode ser compilado na nuvem via GitHub Actions (`.github/workflows/build-apk.yml`). A instalação sobre uma versão anterior exige assinatura compatível.
