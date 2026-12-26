CREATE TABLE drogaria (
    id SMALLINT PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    razao_social VARCHAR(200) NOT NULL CHECK (btrim(razao_social) <> ''),
    nome_fantasia VARCHAR(150) NOT NULL CHECK (btrim(nome_fantasia) <> ''),
    cnpj VARCHAR(14) NOT NULL CHECK (cnpj ~ '^[A-Z0-9]{12}[0-9]{2}$'),
    logradouro VARCHAR(200) NOT NULL CHECK (btrim(logradouro) <> ''),
    numero VARCHAR(20) NOT NULL CHECK (btrim(numero) <> ''),
    complemento VARCHAR(120),
    bairro VARCHAR(100) NOT NULL CHECK (btrim(bairro) <> ''),
    municipio VARCHAR(100) NOT NULL CHECK (btrim(municipio) <> ''),
    uf VARCHAR(2) NOT NULL CHECK (uf IN (
        'AC', 'AL', 'AP', 'AM', 'BA', 'CE', 'DF', 'ES', 'GO',
        'MA', 'MT', 'MS', 'MG', 'PA', 'PB', 'PR', 'PE', 'PI',
        'RJ', 'RN', 'RS', 'RO', 'RR', 'SC', 'SP', 'SE', 'TO'
    )),
    cep VARCHAR(8) NOT NULL CHECK (cep ~ '^[0-9]{8}$'),
    telefone VARCHAR(16) NOT NULL CHECK (telefone ~ '^[+][1-9][0-9]{7,14}$'),
    whatsapp VARCHAR(16) CHECK (whatsapp ~ '^[+][1-9][0-9]{7,14}$'),
    email VARCHAR(254) NOT NULL CHECK (btrim(email) <> ''),
    horario_funcionamento JSONB NOT NULL CHECK (jsonb_typeof(horario_funcionamento) = 'object'),
    fuso_horario VARCHAR(64) NOT NULL CHECK (btrim(fuso_horario) <> ''),
    criado_em TIMESTAMPTZ NOT NULL DEFAULT now(),
    atualizado_em TIMESTAMPTZ NOT NULL DEFAULT now()
);
