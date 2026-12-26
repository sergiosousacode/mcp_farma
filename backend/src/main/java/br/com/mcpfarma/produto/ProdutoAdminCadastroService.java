package br.com.mcpfarma.produto;

import br.com.mcpfarma.importacao.GtinValidator;
import br.com.mcpfarma.produto.dto.ProdutoAdminDTO;
import br.com.mcpfarma.produto.dto.ProdutoCadastroDTO;
import br.com.mcpfarma.produto.dto.ProdutoEstadoDTO;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.util.Optional;

@Service
class ProdutoAdminCadastroService {

    private final ProdutoRepository repository;

    ProdutoAdminCadastroService(ProdutoRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public ProdutoAdminDTO cadastrar(ProdutoCadastroDTO dados) {
        return salvar(new Produto(), dados);
    }

    @Transactional
    public Optional<ProdutoAdminDTO> editar(long id, ProdutoCadastroDTO dados) {
        return repository.buscarParaEdicao(id).map(produto -> salvar(produto, dados));
    }

    @Transactional
    public Optional<ProdutoAdminDTO> atualizarEstado(long id, ProdutoEstadoDTO estado) {
        return repository.buscarParaEdicao(id).map(produto -> {
            produto.atualizarEstado(estado.ativo(), estado.publicavel());
            return ProdutoAdminDTO.de(produto);
        });
    }

    private ProdutoAdminDTO salvar(Produto produto, ProdutoCadastroDTO dados) {
        String nome = normalizar(dados.nome(), "nome");
        String apresentacao = normalizar(dados.apresentacao(), "apresentacao");
        try {
            ProdutoCadastroValidator.validarNomeEApresentacao(nome, apresentacao);
        } catch (IllegalArgumentException erro) {
            throw new DadosInvalidos(erro.getMessage());
        }

        String ean = eanDoCadastro(produto, dados);
        String codigoInterno = textoOpcional(dados.codigoInterno(), 80, "codigoInterno");
        if (ean == null && codigoInterno == null) {
            throw new DadosInvalidos("Informe EAN ou código interno.");
        }

        produto.atualizarCadastro(codigoInterno, ean, nome, apresentacao,
                textoOpcional(dados.principioAtivo(), 200, "principioAtivo"),
                textoOpcional(dados.concentracao(), 100, "concentracao"),
                textoOpcional(dados.fabricante(), 150, "fabricante"),
                textoOpcional(dados.registroMs(), 20, "registroMs"),
                dados.sujeitoPrescricao());
        try {
            // A unicidade do banco decide inclusive quando duas transações usam o mesmo identificador.
            return ProdutoAdminDTO.de(repository.saveAndFlush(produto));
        } catch (DataIntegrityViolationException erro) {
            if (erro.getMostSpecificCause() instanceof SQLException sql && "23505".equals(sql.getSQLState())) {
                throw new ConflitoCadastro("EAN ou código interno já cadastrado.");
            }
            throw erro;
        }
    }

    private static String eanDoCadastro(Produto produto, ProdutoCadastroDTO dados) {
        String eanAtual = produto.getEan();
        if (!dados.eanInformado()) {
            return eanAtual;
        }

        String ean = normalizar(dados.ean(), "ean");
        if (eanAtual != null) {
            if (!eanAtual.equals(ean)) {
                throw new ConflitoCadastro("O EAN cadastrado não pode ser alterado ou removido.");
            }
        } else if (ean != null && !GtinValidator.isValid(ean)) {
            throw new DadosInvalidos("EAN/GTIN inválido: formato ou dígito verificador incorreto.");
        }
        return ean;
    }

    private static String textoOpcional(String valor, int limite, String campo) {
        String texto = normalizar(valor, campo);
        if (texto != null && texto.codePointCount(0, texto.length()) > limite) {
            throw new DadosInvalidos("O campo " + campo + " deve ter até " + limite + " caracteres.");
        }
        return texto;
    }

    private static String normalizar(String valor, String campo) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        if (valor.indexOf(0) >= 0) {
            throw new DadosInvalidos("Conteúdo inválido no campo " + campo + ".");
        }
        return valor.strip();
    }

    static final class DadosInvalidos extends RuntimeException {

        DadosInvalidos(String mensagem) {
            super(mensagem);
        }
    }

    static final class ConflitoCadastro extends RuntimeException {

        ConflitoCadastro(String mensagem) {
            super(mensagem);
        }
    }
}
