# Arquitetura inicial

```text
Aplicativo Android identificado
        │
        │ HTTPS + usuário autenticado
        ▼
Firebase Authentication + Firestore
        │
        │ regras por responsável
        ▼
Painel web hospedado no GitHub Pages
```

O GitHub Pages hospeda somente o painel estático. O Firebase exerce o papel de backend gerenciado, mantendo autenticação, dados e atualizações em tempo real.

## Modelo inicial do Firestore

```text
users/{responsibleUid}
  devices/{deviceId}
    name: string
    online: boolean
    battery: number (0–100)
    locationLabel: string
    usageMinutes: number
    alerts: number
    updatedAt: timestamp
    deviceAuthUid: string
    locations/{locationId}
      latitude: number
      longitude: number
      capturedAt: timestamp
```

## Limites de segurança

- coleta somente após consentimento e concessão das permissões do Android;
- aplicativo monitorado identificável, sem comportamento oculto;
- nenhum acesso a senhas, conteúdo de mensagens, microfone ou câmera;
- retenção curta para localização e exclusão acessível ao responsável;
- acesso isolado por usuário nas regras do banco.

## Vínculo seguro

1. O painel do responsável gera localmente um código aleatório e grava somente seu hash no Firestore.
2. O convite expira em aproximadamente dez minutos.
3. O aplicativo monitorado entra com uma identidade anônima própria e calcula o mesmo hash.
4. Uma transação consome o convite uma única vez e cria o registro do aparelho sob a conta do responsável.
5. As regras permitem que essa identidade atualize somente bateria, presença, uso e localização do próprio aparelho.

Antes da publicação para usuários reais, ative o Firebase App Check e aplique uma política de exclusão para convites expirados e localizações antigas.
