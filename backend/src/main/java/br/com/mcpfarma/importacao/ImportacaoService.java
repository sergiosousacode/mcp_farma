package br.com.mcpfarma.importacao;

import br.com.mcpfarma.importacao.dto.ImportacaoResultadoDTO;
import br.com.mcpfarma.produto.ProdutoCadastroValidator;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.commons.csv.DuplicateHeaderMode;
import org.postgresql.util.PSQLException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Service
public class ImportacaoService {

    private static final List<String> COLUNAS_OBRIGATORIAS =
            List.of("ean", "nome", "apresentacao", "preco", "estoque");

    private static final CSVFormat FORMATO = CSVFormat.DEFAULT.builder()
            .setHeader()
            .setSkipHeaderRecord(true)
            .setIgnoreSurroundingSpaces(true)
            .setDuplicateHeaderMode(DuplicateHeaderMode.DISALLOW)
            .get();

    private final ProdutoImportacaoService produtoImportacaoService;
    private final ImportacaoRepository importacaoRepository;
    private final ImportacaoErroRepository importacaoErroRepository;
    private final TransactionTemplate transacaoDeFalha;

    public ImportacaoService(
            ProdutoImportacaoService produtoImportacaoService,
            ImportacaoRepository importacaoRepository,
            ImportacaoErroRepository importacaoErroRepository,
            PlatformTransactionManager transactionManager) {
        this.produtoImportacaoService = produtoImportacaoService;
        this.importacaoRepository = importacaoRepository;
        this.importacaoErroRepository = importacaoErroRepository;
        this.transacaoDeFalha = new TransactionTemplate(transactionManager);
        this.transacaoDeFalha.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ImportacaoResultadoDTO importarCsv(MultipartFile arquivo) {
        if (arquivo == null || arquivo.isEmpty()) {
            throw new IllegalArgumentException("O arquivo CSV está vazio.");
        }

        String nomeArquivo = arquivo.getOriginalFilename();
        if (nomeArquivo != null && nomeArquivo.codePointCount(0, nomeArquivo.length()) > 255) {
            throw new DadosImportacaoInvalidosException("O nome do arquivo deve ter até 255 caracteres.");
        }
        Importacao importacao = importacaoRepository.save(new Importacao(
                nomeArquivo != null ? nomeArquivo : "arquivo-sem-nome.csv"));

        int cadastrados = 0;
        int atualizados = 0;
        int rejeitados = 0;

        try {
            try (InputStreamReader reader = new InputStreamReader(
                    arquivo.getInputStream(), StandardCharsets.UTF_8);
                 CSVParser parser = FORMATO.parse(reader)) {
                if (!parser.getHeaderMap().keySet().containsAll(COLUNAS_OBRIGATORIAS)) {
                    throw new DadosImportacaoInvalidosException(
                            "Cabeçalho CSV inválido. Colunas obrigatórias: ean, nome, apresentacao, preco e estoque.");
                }

                for (CSVRecord registro : parser) {
                    try {
                        if (salvarLinha(registro)) {
                            cadastrados++;
                        } else {
                            atualizados++;
                        }
                    } catch (DadosImportacaoInvalidosException erro) {
                        int numeroLinha = Math.toIntExact(registro.getRecordNumber() + 1);
                        importacaoErroRepository.save(new ImportacaoErro(importacao, numeroLinha, erro.getMessage()));
                        rejeitados++;
                    }
                }
            }

            int importadas = cadastrados + atualizados;
            int totalLinhas = importadas + rejeitados;
            importacao.finalizar(totalLinhas, importadas, rejeitados);
            importacaoRepository.save(importacao);
            return new ImportacaoResultadoDTO(totalLinhas, cadastrados, atualizados, rejeitados, importacao.getStatus());
        } catch (IOException erro) {
            registrarFalha(importacao, cadastrados + atualizados, rejeitados, erro);
            throw new IllegalStateException("Erro ao processar o arquivo CSV.", erro);
        } catch (RuntimeException erro) {
            registrarFalha(importacao, cadastrados + atualizados, rejeitados, erro);
            throw erro;
        }
    }

    private boolean salvarLinha(CSVRecord registro) {
        for (String coluna : COLUNAS_OBRIGATORIAS) {
            if (!registro.isSet(coluna)) {
                throw new DadosImportacaoInvalidosException("Coluna ausente na linha: " + coluna);
            }
        }

        BigDecimal preco;
        try {
            preco = new BigDecimal(registro.get("preco").trim().replace(",", "."));
        } catch (NumberFormatException erro) {
            throw new DadosImportacaoInvalidosException("Preço inválido: informe um valor decimal.", erro);
        }

        int estoque;
        try {
            estoque = Integer.parseInt(registro.get("estoque").trim());
        } catch (NumberFormatException erro) {
            throw new DadosImportacaoInvalidosException("Estoque inválido: informe um número inteiro.", erro);
        }

        String nome = registro.get("nome").trim();
        String apresentacao = registro.get("apresentacao").trim();
        try {
            ProdutoCadastroValidator.validarPresenca(nome, apresentacao);
        } catch (IllegalArgumentException erro) {
            throw new DadosImportacaoInvalidosException(erro.getMessage());
        }
        if (preco.signum() < 0 || estoque < 0) {
            throw new DadosImportacaoInvalidosException("Preço ou estoque negativo.");
        }

        String ean = registro.get("ean").trim();
        try {
            return produtoImportacaoService.salvar(ean, nome, apresentacao, preco, estoque);
        } catch (DataIntegrityViolationException erro) {
            // A chamada transacional da primeira tentativa já terminou com rollback.
            if (!conflitoDeEan(erro)
                    || !produtoImportacaoService.atualizarExistente(ean, nome, apresentacao, preco, estoque)) {
                throw erro;
            }
            return false;
        }
    }

    private static boolean conflitoDeEan(DataIntegrityViolationException erro) {
        for (Throwable causa = erro.getCause(); causa != null; causa = causa.getCause()) {
            if (causa instanceof PSQLException violacao) {
                var detalhe = violacao.getServerErrorMessage();
                return "23505".equals(violacao.getSQLState())
                        && detalhe != null
                        && "produto".equals(detalhe.getTable())
                        && "produto_ean_key".equals(detalhe.getConstraint());
            }
        }
        return false;
    }

    private void registrarFalha(Importacao importacao, int importadas, int rejeitadas, Exception erro) {
        try {
            transacaoDeFalha.executeWithoutResult(status -> {
                importacao.falhar(importadas + rejeitadas, importadas, rejeitadas);
                importacaoRepository.save(importacao);
            });
        } catch (RuntimeException falhaDeRegistro) {
            if (falhaDeRegistro != erro) {
                erro.addSuppressed(falhaDeRegistro);
            }
        }
    }
}
