# Fôlego — Alívio térmico e fluidez real para Android

Aplicativo Android nativo desenvolvido para monitorar a temperatura real da bateria, controlar aplicativos em segundo plano e executar otimizações genuínas do próprio Android com 1 clique — sem root e sem animações enganosas.

## Recursos principais
- **Medidor térmico em tempo real:** temperatura da bateria (°C), nível, origem de carga, tensão, corrente instantânea (mA), uso de RAM e armazenamento livre.
- **Otimização real em 1 clique (`Dar fôlego agora`):**
  - Limpeza global de cache (`pm trim-caches`), preservando dados, conversas e logins.
  - Encerramento seguro de apps em segundo plano (`am force-stop`), respeitando sua lista de proteção.
  - Ajuste de fluidez das animações do sistema (`0.5x`, `0x` ou restaurar `1.0x`).
  - Economia de energia automática quando o aparelho estiver quente.
- **Alívio térmico:** reduz brilho, pausa apps fora da proteção e ajuda o aparelho a esfriar.
- **Otimização nativa ART:** aciona `cmd package bg-dexopt-job` para acelerar abertura de apps.
- **Atalho na barra de notificações (Quick Settings Tile):** otimize de qualquer tela sem precisar abrir o app.
- **Monitoramento e alerta térmico opcional:** notificação discreta de °C com alerta automático ao ultrapassar 39 °C, 41 °C ou 43 °C.
- **Lista de proteção editável:** WhatsApp, bancos, alarme, teclado, discador e launcher já são protegidos automaticamente.
- **Histórico local real:** gráfico de variação térmica e registro antes/depois de cada otimização.

## Modo Turbo (Shizuku — sem root)
O Android impede que apps comuns limpem cache global ou encerrem outros apps em segundo plano. O Fôlego funciona no modo padrão logo após instalar e, ao conectar com o **Shizuku** (via Depuração sem fio nativa do Android 11+, sem root e sem PC), destrava todas as ações automáticas reais em 1 clique.

## Compilação
O APK é compilado automaticamente na nuvem via GitHub Actions (`.github/workflows/build-apk.yml`) e publicado na aba **Releases**.
