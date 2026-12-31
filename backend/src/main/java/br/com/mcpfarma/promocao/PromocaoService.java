package br.com.mcpfarma.promocao;

import br.com.mcpfarma.preco.PrecoRepository;
import br.com.mcpfarma.produto.Produto;
import br.com.mcpfarma.produto.ProdutoRepository;
import org.postgresql.util.PSQLException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;

@Service
@Transactional(readOnly = true)
class PromocaoService {

    private final ProdutoRepository produtos;
    private final PrecoRepository precos;
    private final PromocaoRepository promocoes;
    private final Clock clock;

    PromocaoService(ProdutoRepository produtos, PrecoRepository precos, PromocaoRepository promocoes, Clock clock) {
        this.produtos = produtos;
        this.precos = precos;
        this.promocoes = promocoes;
        this.clock = clock;
    }

    public PromocaoDTO.Pagina listar(long produtoId, PageRequest paginacao) {
        if (!produtos.existsById(produtoId)) {
            throw produtoAusente();
        }
        var pagina = promocoes.findByProdutoIdOrderByInicioDescIdDesc(produtoId, paginacao).map(PromocaoDTO::de);
        return new PromocaoDTO.Pagina(pagina.getContent(), pagina.getNumber(), pagina.getSize(),
                pagina.getTotalElements(), pagina.getTotalPages());
    }

    public PromocaoDTO buscar(long produtoId, long promocaoId) {
        return PromocaoDTO.de(buscarPromocao(produtoId, promocaoId));
    }

    @Transactional
    public PromocaoDTO cadastrar(long produtoId, PromocaoDTO.Cadastro dados) {
        Produto produto = bloquearProduto(produtoId);
        Instant agora = clock.instant();
        validarDados(dados.precoPromocional(), dados.inicio(), dados.fim());
        Promocao promocao = new Promocao(produto, dados.precoPromocional(), dados.inicio(), dados.fim(), dados.ativa());
        validarFimFuturo(promocao.getFim(), agora);
        validarPrecoBase(produtoId, promocao.getPrecoPromocional());
        if (promocao.isAtiva()) {
            validarSobreposicao(produtoId, promocao.getInicio(), promocao.getFim(), null);
        }
        return salvar(promocao);
    }

    @Transactional
    public PromocaoDTO editar(long produtoId, long promocaoId, PromocaoDTO.Edicao dados) {
        bloquearProduto(produtoId);
        Promocao promocao = buscarPromocao(produtoId, promocaoId);
        Instant agora = clock.instant();
        validarDados(dados.precoPromocional(), dados.inicio(), dados.fim());
        OffsetDateTime inicio = Promocao.normalizarInstante(dados.inicio());
        OffsetDateTime fim = Promocao.normalizarInstante(dados.fim());
        validarFimFuturo(promocao.getFim(), agora);
        validarFimFuturo(fim, agora);
        if (!promocao.getInicio().toInstant().isAfter(agora) && !promocao.getInicio().isEqual(inicio)) {
            throw new Falha(HttpStatus.CONFLICT, "INICIO_IMUTAVEL", "O início de uma promoção já iniciada é imutável.");
        }
        if (promocao.getPrecoPromocional().compareTo(dados.precoPromocional()) != 0) {
            validarPrecoBase(produtoId, dados.precoPromocional());
        }
        if (promocao.isAtiva()) {
            validarSobreposicao(produtoId, inicio, fim, promocaoId);
        }
        promocao.atualizarDados(dados.precoPromocional(), inicio, fim);
        return salvar(promocao);
    }

    @Transactional
    public PromocaoDTO atualizarEstado(long produtoId, long promocaoId, PromocaoDTO.Estado estado) {
        bloquearProduto(produtoId);
        Promocao promocao = buscarPromocao(produtoId, promocaoId);
        if (estado.ativa() == null) {
            throw new Falha(HttpStatus.BAD_REQUEST, "ENTRADA_INVALIDA", "Ativa é obrigatória.");
        }
        if (estado.ativa()) {
            validarFimFuturo(promocao.getFim(), clock.instant());
            validarSobreposicao(produtoId, promocao.getInicio(), promocao.getFim(), promocaoId);
        }
        promocao.atualizarEstado(estado.ativa());
        return salvar(promocao);
    }

    private Produto bloquearProduto(long produtoId) {
        return produtos.buscarParaEdicao(produtoId).orElseThrow(PromocaoService::produtoAusente);
    }

    private Promocao buscarPromocao(long produtoId, long promocaoId) {
        return promocoes.findByIdAndProdutoId(promocaoId, produtoId).orElseThrow(
                () -> new Falha(HttpStatus.NOT_FOUND, "PROMOCAO_NAO_ENCONTRADA", "Promoção não encontrada no produto."));
    }

    private static Falha produtoAusente() {
        return new Falha(HttpStatus.NOT_FOUND, "PRODUTO_NAO_ENCONTRADO", "Produto não encontrado.");
    }

    private static void validarDados(BigDecimal preco, OffsetDateTime inicio, OffsetDateTime fim) {
        try {
            Promocao.validarDados(preco, inicio, fim);
        } catch (IllegalArgumentException erro) {
            throw new Falha(HttpStatus.BAD_REQUEST, "ENTRADA_INVALIDA", erro.getMessage());
        }
    }

    private static void validarFimFuturo(OffsetDateTime fim, Instant agora) {
        if (!fim.toInstant().isAfter(agora)) {
            throw new Falha(HttpStatus.CONFLICT, "FIM_NAO_FUTURO", "O fim da promoção deve estar no futuro.");
        }
    }

    private void validarPrecoBase(long produtoId, BigDecimal precoPromocional) {
        if (precos.findFirstByProdutoIdOrderByRegistradoEmDescIdDesc(produtoId)
                .filter(preco -> preco.getValor().compareTo(precoPromocional) > 0).isEmpty()) {
            throw new Falha(HttpStatus.CONFLICT, "PRECO_BASE_INELEGIVEL",
                    "O preço-base vigente deve existir e ser superior ao preço promocional.");
        }
    }

    private void validarSobreposicao(long produtoId, OffsetDateTime inicio, OffsetDateTime fim, Long ignorarId) {
        if (promocoes.existeSobreposicao(produtoId, inicio, fim, ignorarId)) {
            throw conflitoDePeriodo(null);
        }
    }

    private PromocaoDTO salvar(Promocao promocao) {
        try {
            return PromocaoDTO.de(promocoes.saveAndFlush(promocao));
        } catch (DataIntegrityViolationException erro) {
            if (erro.getMostSpecificCause() instanceof PSQLException sql
                    && "23P01".equals(sql.getSQLState())
                    && sql.getServerErrorMessage() != null
                    && "promocao".equals(sql.getServerErrorMessage().getTable())
                    && "promocao_ativa_sem_sobreposicao".equals(sql.getServerErrorMessage().getConstraint())) {
                throw conflitoDePeriodo(erro);
            }
            throw erro;
        }
    }

    private static Falha conflitoDePeriodo(Throwable causa) {
        return new Falha(HttpStatus.CONFLICT, "PERIODO_SOBREPOSTO",
                "O período se sobrepõe a outra promoção ativa do produto.", causa);
    }

    static final class Falha extends RuntimeException {

        final HttpStatus status;
        final String codigo;

        Falha(HttpStatus status, String codigo, String mensagem) {
            this(status, codigo, mensagem, null);
        }

        Falha(HttpStatus status, String codigo, String mensagem, Throwable causa) {
            super(mensagem, causa);
            this.status = status;
            this.codigo = codigo;
        }
    }
}
