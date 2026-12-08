# Wedding API

Backend de uma plataforma de casamento que reúne convites, confirmação de
presença e lista de presentes. O projeto nasceu para organizar meu próprio
casamento. A ideia é dar aos convidados um lugar para consultar o convite,
confirmar a presença da família e escolher um presente, enquanto os
organizadores acompanham os preparativos pelo painel administrativo.

Este repositório contém a API REST. A interface usada pelos convidados e
organizadores fica no repositório `project-wedding-front`.

## O que a plataforma oferece

### Para convidados

- **Convite por família.** Um código dá acesso ao grupo do convidado, às
  informações da cerimônia e da recepção e ao prazo de confirmação.
- **Confirmação de presença.** Cada pessoa do grupo tem sua própria resposta.
  O convidado pode rever as respostas da família até o fim do prazo.
- **Lista de presentes.** O catálogo mostra as categorias, a disponibilidade
  e as opções de pagamento. O pagamento é feito no Mercado Pago Checkout Pro,
  com cartão ou PIX conforme a configuração.

### Para organizadores

- **Gestão do casamento.** Cadastro do evento, dos grupos de convite, dos
  convidados e dos fornecedores, com controle de presença e dos códigos de
  acesso.
- **Gestão da lista de presentes.** Cadastro e categorização de presentes,
  controle de estoque e ativação de itens no catálogo.
- **Acompanhamento pelo painel.** Resumo de confirmações, presentes recebidos
  e pedidos pendentes, com filtros por família e dados para exportação.
  Pagamentos em revisão aparecem em uma lista própria.

## Como o backend funciona

**Acesso.** Organizadores e convidados têm sessões com permissões distintas.
O acesso de convidados fica vinculado ao grupo do convite. As sessões são
persistidas no PostgreSQL com Spring Session JDBC. O login por convite limita
tentativas e pode exigir um desafio Cloudflare Turnstile.

**Pedidos e pagamentos.** A API calcula preço e taxas com os dados do
catálogo e reserva o estoque ao criar um pedido. As requisições de checkout
usam chaves de idempotência para que uma tentativa repetida possa retomar o
pedido correspondente. Os dados do cartão ficam no checkout do Mercado Pago.
A conciliação processa notificações assinadas e acompanha expirações,
pagamentos em atraso, estornos e chargebacks.

**Código e persistência.** A organização por domínio separa evento, convidados,
presentes e administração. Controllers definem o contrato HTTP, serviços
coordenam regras e transações, e repositórios acessam o banco. Os contratos
usam DTOs de request e response, com builders Lombok nas respostas adequadas
a esse formato. O histórico do schema fica nas
[migrations do Flyway](src/main/resources/db/migration).

## Tecnologias e entrega

| Área | Tecnologias |
| --- | --- |
| API | Java 21, Spring Boot 4, Spring MVC e Lombok |
| Segurança e sessões | Spring Security, Spring Session JDBC e Cloudflare Turnstile |
| Dados | PostgreSQL 18, Spring Data JPA e Flyway |
| Pagamentos | Mercado Pago Checkout Pro |
| Build e testes | Maven Wrapper, JUnit e Testcontainers |
| Entrega | GitHub Actions e AWS Lambda |

Os testes de integração usam PostgreSQL em container e simulam as respostas
HTTP do Mercado Pago. O [workflow do backend](.github/workflows/backend.yml)
valida o projeto, empacota a aplicação para AWS Lambda e aplica as migrations
antes do deploy de homologação.

## Licença

Este repositório ainda não tem uma licença definida.
