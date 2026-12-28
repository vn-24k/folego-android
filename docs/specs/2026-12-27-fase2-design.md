# Fôlego v1.2 — Especificação da Fase 2

## Objetivo
Transformar o Fôlego em uma ferramenta realmente indispensável no uso diário com:
1. **Compilação nativa ART seletiva e inteligente (`ArtOptimizer`)**
2. **4 Modos de Perfil em 1 toque com snapshot/rollback (`ProfileManager`)**
3. **Favoritos de desempenho (`speed`) e 2º atalho na barra de notificações (`Modo Frio`)**

## Componentes da Fase 2

### 1. `ArtOptimizer`
- Mantém mapa `packageName -> lastUpdateTime` em `OptimizationStore`.
- Detecta automaticamente quais apps de usuário foram atualizados desde a última compilação.
- **Modo equilibrado (`speed-profile`):** compila apenas os apps de usuário desatualizados (rápido e econômico).
- **Modo prioridade máxima (`speed`):** compila completamente apenas os apps marcados como **Favoritos** (limite recomendado: até 5 apps/jogos).
- Salva timestamp real somente quando a compilação retorna sucesso (`exitCode == 0`).

### 2. `ProfileManager`
Quatro perfis mutuamente exclusivos com persistência do modo ativo e rollback seguro:
- **`DAILY` (Dia a Dia):** restaura ajustes temporários de brilho, economia e taxa de atualização caso venha de `GAME` ou `COOL_CHARGE`; aplica fluidez preferida (`0.5x` padrão).
- **`GAME` (Jogo / Foco):** salva snapshot do estado anterior, contém até 8 apps fora da proteção, encerra processos pesados, limpa cache global e ajusta `peak_refresh_rate` para a taxa preferida de jogo (ex.: `0` automático / `60` / `90` / `120` Hz).
- **`COOL_CHARGE` (Frio / Carga):** salva snapshot, contém vilões, ativa economia de energia, reduz brilho para 25% e limita `peak_refresh_rate` a `60 Hz`.
- **`RESCUE` (Resgate RAM):** foco em ZRAM/Swap crítico — encerra vilões com alto consumo de RSS/CPU fora da proteção, contém fundo, limpa cache global e mostra antes/depois de RAM **e** Swap/ZRAM.

### 3. Quick Settings Tiles
- **`QuickBoostTileService`:** exibe temperatura e modo ativo; toque dispara otimização rápida.
- **`CoolModeTileService`:** alterna **Modo Frio / Dia a Dia** direto da barra de notificações em 1 toque.

### 4. Interface
- **Aba Início:** seletor 2x2 de modos (**Dia a Dia**, **Jogo / Foco**, **Frio / Carga**, **Resgate RAM**) destacando o modo ativo + botão **Voltar ao Dia a Dia** quando um modo temporário estiver ativo.
- **Aba Apps:** botão **★ Favorito** (ART `speed`) em cada app + filtro **Favoritos**.
- **Aba Ajustes:** preferência de **Taxa de atualização no Modo Jogo** (`Auto / 60 / 90 / 120 Hz`) + contador de apps pendentes de recompilação ART.
