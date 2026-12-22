# Estoque do Carro

Aplicativo Android offline para controle de estoque e vendas em veículo.

## Tecnologias
- Kotlin 1.9.24 e Android Gradle Plugin 8.5.2
- Jetpack Compose / Material 3
- Room (SQLite) com migrações explícitas
- KSP

## Funcionalidades presentes no código
- Cadastro, edição, fotos e organização de produtos
- Estoque, carga e reposição
- Novo pedido, histórico, cancelamento e estorno
- Pedidos pendentes de pesagem e registro do peso real
- Histórico de movimentações
- Backup e restauração
- Testes unitários e instrumentados

## Compilação
Abra a pasta do repositório no Android Studio e aguarde a sincronização do Gradle.

O GitHub Actions executa os testes unitários e gera um APK Debug para instalação e validação.

## Segurança
Não versionar arquivos .jks/.keystore, senhas ou tokens. A assinatura de distribuição deve ser configurada separadamente, fora do repositório.
