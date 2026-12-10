# MCP Farma — Etapa 1

Base de desenvolvimento: Java 21, Spring Boot 3.5.7, PostgreSQL 16, Flyway.

## Pré-requisitos
- JDK 21
- Maven 3.9+
- Docker + Docker Compose

## Executar
```bash
docker compose up -d db
cd backend
mvn spring-boot:run
```

## Acesso local e produção

A aplicação escuta em `127.0.0.1:8080` por padrão. O PostgreSQL de desenvolvimento
também publica a porta somente em loopback. Os testes com PostgreSQL descartável
usam uma porta dinâmica em loopback. No GitHub Actions, execute o Maven no próprio
runner Linux com Docker local, de modo que Maven e as portas publicadas compartilhem o host.

Em produção, publique REST e MCP apenas por HTTPS. Termine TLS em um proxy
confiável e mantenha a porta 8080 acessível somente ao proxy. Se o proxy estiver em
outro host ou container, configure `SERVER_ADDRESS` e as regras da rede privada
para permitir esse acesso sem publicar a porta diretamente na internet. Use
credenciais administrativas e de banco exclusivas do ambiente.

Para importação administrativa por navegador atrás de um proxy, defina
`MCP_FARMA_IMPORTACAO_ORIGEM` com a origem pública exata, por exemplo
`https://admin.exemplo.com`, sem caminho. A aplicação ignora cabeçalhos de
encaminhamento nessa decisão. Sem essa configuração, usa esquema, host e porta
da requisição direta.

O POST de importação bloqueia sinais de outra origem e continua aceitando
clientes REST sem `Origin` e `Sec-Fetch-Site`. Essa verificação complementar
depende dos sinais do navegador. Clientes administrativos futuros no navegador
devem usar também tokens CSRF.

## Verificar
```bash
curl http://localhost:8080/actuator/health
curl 'http://localhost:8080/api/v1/produtos?nome=dipirona'
```

O endpoint retorna `[]` até existir catálogo importado.

## Estado atual
- Banco e tabelas criados automaticamente pelo Flyway na inicialização.
- Entidade Produto e consulta REST de produtos implementadas.
- **Ainda não há importação CSV/XLSX**, cadastro administrativo, autenticação, serviços de preço/promoção, MCP ou IA.
- O endpoint de busca é uma interface técnica inicial, não uma API pública de produção.
- `DB_PASSWORD` é um valor de desenvolvimento; altere antes de qualquer implantação.
- `publicavel` começa `false` por segurança regulatória.

## Próxima etapa
Criar DTOs, validação de GTIN, importação CSV com transações por lote, relatórios de erros e testes de integração. Depois adicionar XLSX via Apache POI, controle de acesso e ferramentas MCP somente leitura.
