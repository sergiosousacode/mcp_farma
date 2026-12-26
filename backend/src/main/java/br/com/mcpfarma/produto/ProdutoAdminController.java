package br.com.mcpfarma.produto;

import br.com.mcpfarma.produto.dto.ProdutoAdminDTO;
import br.com.mcpfarma.produto.dto.ProdutoAdminPaginaDTO;
import br.com.mcpfarma.produto.dto.ProdutoCadastroDTO;
import br.com.mcpfarma.produto.dto.ProdutoEstadoDTO;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.net.URI;

@RestController
@RequestMapping(ProdutoAdminController.ROTA)
class ProdutoAdminController {

    static final String ROTA = "/api/v1/admin/produtos";

    private final ProdutoAdminConsultaService consultaService;
    private final ProdutoAdminCadastroService cadastroService;

    ProdutoAdminController(ProdutoAdminConsultaService consultaService, ProdutoAdminCadastroService cadastroService) {
        this.consultaService = consultaService;
        this.cadastroService = cadastroService;
    }

    @GetMapping
    ProdutoAdminPaginaDTO listar(
            @RequestParam(name = "nome", required = false) String nome,
            @RequestParam(name = "ean", required = false) String ean,
            @RequestParam(name = "codigoInterno", required = false) String codigoInterno,
            @RequestParam(name = "ativo", required = false) String ativo,
            @RequestParam(name = "publicavel", required = false) String publicavel,
            @RequestParam(name = "page", required = false) String page,
            @RequestParam(name = "size", required = false) String size) {
        int pagina = inteiro(page, 0, 0, Integer.MAX_VALUE, "page");
        int tamanho = inteiro(size, 20, 1, 100, "size");
        if ((long) pagina * tamanho > Integer.MAX_VALUE) {
            throw new ParametroInvalido("page");
        }

        return consultaService.listar(
                texto(nome == null ? null : nome.strip(), 200, "nome"),
                texto(ean, 14, "ean"),
                texto(codigoInterno, 80, "codigoInterno"),
                booleano(ativo, "ativo"),
                booleano(publicavel, "publicavel"),
                pagina,
                tamanho);
    }

    @GetMapping("/{id}")
    ResponseEntity<ProdutoAdminDTO> buscar(@PathVariable("id") long id) {
        validarId(id);
        return ResponseEntity.of(consultaService.buscarPorId(id));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ProdutoAdminDTO> cadastrar(@RequestBody ProdutoCadastroDTO entrada) {
        var produto = cadastroService.cadastrar(entrada);
        return ResponseEntity.created(URI.create(ROTA + "/" + produto.id())).body(produto);
    }

    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ProdutoAdminDTO> editar(@PathVariable("id") long id, @RequestBody ProdutoCadastroDTO entrada) {
        validarId(id);
        return ResponseEntity.of(cadastroService.editar(id, entrada));
    }

    @PutMapping(path = "/{id}/estado", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ProdutoAdminDTO> atualizarEstado(
            @PathVariable("id") long id, @RequestBody ProdutoEstadoDTO estado) {
        validarId(id);
        return ResponseEntity.of(cadastroService.atualizarEstado(id, estado));
    }

    private static void validarId(long id) {
        if (id <= 0) {
            throw new ParametroInvalido("id");
        }
    }

    @ExceptionHandler(ProdutoAdminCadastroService.DadosInvalidos.class)
    ResponseEntity<ErroCadastro> cadastroInvalido(ProdutoAdminCadastroService.DadosInvalidos erro) {
        return ResponseEntity.badRequest().body(new ErroCadastro(erro.getMessage()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErroCadastro> corpoInvalido() {
        return ResponseEntity.badRequest().body(new ErroCadastro("Corpo da requisição inválido."));
    }

    @ExceptionHandler(ProdutoAdminCadastroService.ConflitoCadastro.class)
    ResponseEntity<ErroCadastro> conflitoCadastro(ProdutoAdminCadastroService.ConflitoCadastro erro) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErroCadastro(erro.getMessage()));
    }

    @ExceptionHandler(ParametroInvalido.class)
    ResponseEntity<ErroParametro> parametroInvalido(ParametroInvalido erro) {
        return erroDeParametro(erro.parametro);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ErroParametro> tipoInvalido(MethodArgumentTypeMismatchException erro) {
        return erroDeParametro(erro.getName());
    }

    private static ResponseEntity<ErroParametro> erroDeParametro(String parametro) {
        return ResponseEntity.badRequest().body(new ErroParametro("Parâmetro inválido.", parametro));
    }

    private static int inteiro(String valor, int padrao, int minimo, int maximo, String parametro) {
        if (valor == null) {
            return padrao;
        }
        int numero;
        try {
            numero = Integer.parseInt(valor);
        } catch (NumberFormatException erro) {
            throw new ParametroInvalido(parametro);
        }
        if (numero < minimo || numero > maximo) {
            throw new ParametroInvalido(parametro);
        }
        return numero;
    }

    private static String texto(String valor, int maximo, String parametro) {
        if (valor != null && (valor.isBlank() || valor.indexOf(0) >= 0
                || valor.codePointCount(0, valor.length()) > maximo)) {
            throw new ParametroInvalido(parametro);
        }
        return valor;
    }

    private static Boolean booleano(String valor, String parametro) {
        if (valor == null) {
            return null;
        }
        if ("true".equalsIgnoreCase(valor)) {
            return true;
        }
        if ("false".equalsIgnoreCase(valor)) {
            return false;
        }
        throw new ParametroInvalido(parametro);
    }

    record ErroParametro(String mensagem, String parametro) {
    }

    record ErroCadastro(String mensagem) {
    }

    private static final class ParametroInvalido extends RuntimeException {

        private final String parametro;

        private ParametroInvalido(String parametro) {
            this.parametro = parametro;
        }
    }
}
