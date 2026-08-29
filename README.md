# Controle Parental

Protótipo acadêmico de um sistema transparente de controle parental para Android.

## O que já existe

- painel web responsivo com modo de demonstração;
- integração opcional com Firebase Authentication e Firestore;
- regras iniciais de segurança do Firestore;
- documentação da arquitetura e do modelo de dados;
- configuração para publicar o painel no GitHub Pages.
- aplicativo Android inicial com consentimento explícito, bateria e consulta pontual de localização.

## Executar localmente

Abra `web/index.html` no navegador. Sem configuração do Firebase, o painel utiliza dados fictícios claramente identificados como demonstração.

Para evitar limitações de módulos JavaScript no navegador, também é possível iniciar um servidor local:

```powershell
cd web
python -m http.server 8080
```

Depois, acesse `http://localhost:8080`.

## Conectar ao Firebase

1. Crie um projeto no Firebase Console.
2. Ative Authentication com e-mail/senha e crie uma conta para o responsável.
3. Crie um banco Firestore.
4. Confira a configuração pública em `web/firebase-config.js`.
5. Publique `firebase/firestore.rules` nas regras do Firestore.

Para publicar as regras, instale Node.js, Firebase CLI e execute na raiz do projeto:

```powershell
Copy-Item .firebaserc.example .firebaserc
# Edite .firebaserc e informe o ID real do projeto.
firebase login
firebase deploy --only firestore:rules
```

O painel autenticado gera um convite aleatório de uso único para vincular um celular. O vínculo é concluído em uma transação protegida pelas regras do Firestore e funciona no plano gratuito Spark, sem Cloud Functions.

Não coloque chaves administrativas, arquivos de conta de serviço ou senhas no GitHub. A configuração web do Firebase pode acompanhar o painel público porque apenas identifica o projeto; a proteção efetiva dos dados depende de autenticação e das regras do Firestore.

## Publicação no GitHub Pages

O workflow em `.github/workflows/pages.yml` publica a pasta `web` automaticamente. No repositório do GitHub, habilite **Settings → Pages → Source: GitHub Actions**.

## Próximas etapas

1. Implementar vínculo por convite entre responsável e dispositivo.
2. Enviar somente bateria, presença e localização autorizada.
3. Adicionar histórico, alertas e testes das regras de acesso.

## Aplicativo Android

Abra a pasta `android-app` no Android Studio. O projeto usa JDK 17, Android SDK 35 e requer um aparelho ou emulador com Android 8.0 ou posterior.

A versão atual:

- mostra claramente quando o usuário autorizou o monitoramento;
- lê o nível de bateria;
- solicita permissão do Android antes de consultar a localização;
- não executa em segundo plano;
- ainda não transmite nenhum dado pela internet.

O Gradle Wrapper não foi incluído porque o Gradle/Android Studio não está instalado neste ambiente. Ao abrir o projeto, o Android Studio poderá sincronizar as dependências e executar a aplicação.

### Conectar o Android ao Firebase

1. No Firebase Console, adicione um aplicativo Android com o pacote `com.familia.controleparental`.
2. Baixe `google-services.json` e coloque em `android-app/app/google-services.json`.
3. Em Authentication, habilite o provedor **Anônimo** para a identidade limitada dos aparelhos.
4. Abra `android-app` no Android Studio e sincronize o Gradle.
5. No painel web, entre como responsável e gere um convite em **Vincular aparelho**.
6. No Android, marque o consentimento, cole o convite e toque em **Vincular aparelho**.

Depois do vínculo, o aplicativo pode atualizar bateria e localização pontual somente com o consentimento marcado. O código do convite não é salvo no aparelho.

Este projeto não deve ser usado como aplicativo oculto nem para capturar mensagens, microfone, câmera ou credenciais.
