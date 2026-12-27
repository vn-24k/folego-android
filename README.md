# Fôlego — Alívio térmico e fluidez real para Android

Aplicativo Android nativo desenvolvido para monitorar a temperatura real, diagnosticar gargalos de CPU/RAM/Swap (ZRAM), conter apps abusivos em segundo plano e executar otimizações genuínas do próprio Android — sem root e sem promessas falsas.

## Recursos principais (v1.1.0 — Fase 1)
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
O APK é compilado automaticamente na nuvem via GitHub Actions (`.github/workflows/build-apk.yml`) e publicado na aba **Releases**.
