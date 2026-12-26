# Fôlego — Design Técnico do Aplicativo Android

## Objetivo
Aplicativo Android nativo, ultra-leve e honesto para monitoramento térmico, fluidez e otimização real de desempenho em poucos cliques — sem processos falsos e sem root.

## Arquitetura de Duas Camadas
1. **Camada Padrão (sem configuração extra):**
   - Telemetria real da bateria (`BatteryManager`): temperatura (°C), nível (%), saúde, tensão (V), fonte de energia e corrente instantânea (mA).
   - Leitura real de memória RAM (`ActivityManager.MemoryInfo`) e armazenamento (`StatFs`).
   - Histórico térmico persistido em disco (`OptimizationStore`).
   - Alertas de superaquecimento via notificação (serviço opcional leve em primeiro plano).
   - Identificação de apps usados recentemente (`UsageStatsManager`, quando concedido).
   - Atalhos de 1 clique para configurações nativas, redução de brilho (`WRITE_SETTINGS`) e guia assistido de alívio térmico.

2. **Camada Turbo (via Shizuku — sem root, via Depuração sem fio do Android 11+):**
   - `UserService` dedicado (`FolegoShellService` via AIDL `IShellService`) com operações restritas e seguras:
     - **Limpeza real de cache global:** `pm trim-caches 999999999999` (não apaga dados, conversas ou logins).
     - **Encerramento seletivo de segundo plano:** `am force-stop <pacote>` somente em apps de usuário fora da lista de proteção e fora da lista de segurança do sistema.
     - **Ajuste de fluidez:** `settings put global window_animation_scale`, `transition_animation_scale` e `animator_duration_scale` (`0.5x`, `0.0x` ou restaurar `1.0x`).
     - **Otimização nativa ART:** `cmd package bg-dexopt-job` (compila perfis de aplicativos para abertura mais rápida e menos engasgos).
     - **Alívio térmico:** pausa de apps fora da lista de proteção, economia de energia (`cmd power set-mode 1` quando suportado) e ajuste de brilho.
     - **Leitura de processos em execução:** `am get-running` / `ps` / `dumpsys activity processes` para identificar apps ativos em segundo plano.

## Segurança e Integridade
- Nunca executa `pm clear`, desinstalação ou comandos arbitrários enviados pela interface.
- Lista de proteção automática para apps essenciais (WhatsApp, bancos, relógio, discador, teclado, launcher, Shizuku e o próprio Fôlego), totalmente editável pelo usuário.
- Botão permanente de restauração das animações originais (`1.0x`).
- Zero coleta ou envio de dados para servidores externos: 100% local.

## Experiência e Interface
- Visual limpo e editorial em paleta escura mineral (`#0F171A`, `#162226`, `#2EC4B6`), otimizada para economia em telas OLED e leitura rápida.
- Navegação inferior de 4 abas: **Início**, **Apps**, **Saúde** e **Ajustes**.
- Atalho rápido na barra de notificações (`QuickSettingsTileService`) para executar o ciclo de otimização com 1 toque de qualquer tela.
- Build automatizado via GitHub Actions (AGP 8.2.2, Kotlin 1.9.22, Gradle 8.5, JDK 17) com publicação direta de Release contendo o APK pronto para instalação.
