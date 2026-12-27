# Fôlego v1.1 — Especificação da Fase 1

## Objetivo
Evoluir o Fôlego de um otimizador baseado em `force-stop` genérico para um orquestrador inteligente de desempenho e alívio térmico para Android 12+ (sem root, via Shizuku), com foco real em aparelhos com pressão de memória/ZRAM (ex.: 4 GB RAM com Swap elevado).

## Princípios de engenharia
- **Medir antes de agir:** ler CPU%, RAM (RSS), Swap/ZRAM, pressão de memória (PSI) e zonas térmicas antes de pausar ou conter qualquer app.
- **Conter antes de matar:** priorizar `App Standby Bucket restricted` + `AppOps RUN_ANY_IN_BACKGROUND ignore` (e `pm suspend` opcional) em vez de `force-stop` repetitivo que causa *cold start*.
- **Tudo reversível:** salvar estado anterior antes de qualquer contenção ou intervenção térmica (rollback automático quando esfriar ou manual em 1 toque).
- **Segurança estrita:** manter `IShellService.aidl` com métodos tipados, validação por regex/allowlist e bloqueio fixo de pacotes essenciais do sistema — sem execução arbitrária de shell.
- **Baixíssimo custo próprio:** monitoramento com polling adaptativo (20s com tela ligada / 60s com tela desligada).

## Escopo da Fase 1
1. **Raio-X de Vilões (`SystemDiagnostics`):**
   - Swap/ZRAM e PSI via `/proc/meminfo` e `/proc/pressure/memory` (funciona mesmo sem Shizuku).
   - CPU% e RSS (MB) por app via `top -b -n 1` (fallback `ps -A -o PCPU,RSS,NAME`).
   - Parser estruturado de `dumpsys thermalservice` (status de throttling e zonas térmicas).
   - Resumo de wakelocks ativos via `dumpsys power`.
   - Taxa de aquecimento (°C/min) calculada sobre amostras recentes.
2. **Contenção Persistente (`ContainmentManager`):**
   - Salva estado prévio (`bucket`, `appops`, `suspended`) antes de conter um pacote.
   - Suporta restauração individual ou restauração em lote (`Restaurar tudo`).
3. **Motor Térmico em 3 Níveis com Auto-Reversão (`ThermalEngine`):**
   - Nível 1 (`>= 38 °C` ou subida `>= +1,2 °C/min` acima de `36 °C`): contenção silenciosa dos top vilões fora da proteção.
   - Nível 2 (`>= 40 °C`): salva snapshot (brilho, modo, economia, refresh rate), ativa economia, reduz brilho e para apenas vilões ativos pesados.
   - Nível 3 (`>= 42 °C`): alerta crítico, reduz taxa de atualização para 60 Hz (se suportado), baixa brilho e pausa apps não protegidos em consumo ativo.
   - Auto-reversão com histerese (`< 37 °C` por >= 2 min): restaura ajustes exatamente aos valores anteriores.
4. **Otimização Orientada a Vilões (`OptimizerEngine`):**
   - O botão principal agora usa métricas reais de CPU/RAM e pressão de Swap/ZRAM em vez de `force-stop` cego.
   - Suporta `cmd package compile -m speed-profile <pkg>` e `-m speed <pkg>` para preparo seletivo.
5. **Interface atualizada:**
   - Card **Raio-X de Vilões** na aba Início com botão rápido **Conter** e indicador de **Swap/ZRAM** e **°C/min**.
   - Filtro **Contidos** na aba Apps com métricas de **CPU% / RAM**, badge de status e botão **Conter / Restaurar**.
   - Painel técnico ampliado na aba Saúde e controles de **Alívio térmico automático** e **Restaurar tudo** na aba Ajustes.
