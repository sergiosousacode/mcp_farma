package br.com.mcpfarma.promocao;

import org.springframework.data.domain.PageRequest;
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
import org.springframework.web.util.UriComponentsBuilder;

@RestController
@RequestMapping(PromocaoController.ROTA)
class PromocaoController {

    static final String ROTA = "/api/v1/admin/produtos/{id}/promocoes";

    private final PromocaoService service;

    PromocaoController(PromocaoService service) {
        this.service = service;
    }

    @GetMapping
    PromocaoDTO.Pagina listar(
            @PathVariable("id") long id,
            @RequestParam(name = "page", required = false) String page,
            @RequestParam(name = "size", required = false) String size) {
        validarId(id, "id");
        int pagina = inteiro(page, 0, 0, Integer.MAX_VALUE, "page");
        int tamanho = inteiro(size, 20, 1, 100, "size");
        if ((long) pagina * tamanho > Integer.MAX_VALUE) {
            throw parametroInvalido("page");
        }
        return service.listar(id, PageRequest.of(pagina, tamanho));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PromocaoDTO> cadastrar(@PathVariable("id") long id, @RequestBody PromocaoDTO.Cadastro dados) {
        validarId(id, "id");
        var promocao = service.cadastrar(id, dados);
        var local = UriComponentsBuilder.fromPath(ROTA + "/{promocaoId}").buildAndExpand(id, promocao.id()).toUri();
        return ResponseEntity.created(local).body(promocao);
    }

    @GetMapping("/{promocaoId}")
    PromocaoDTO buscar(@PathVariable("id") long id, @PathVariable("promocaoId") long promocaoId) {
        validarId(id, "id");
        validarId(promocaoId, "promocaoId");
        return service.buscar(id, promocaoId);
    }

    @PutMapping(path = "/{promocaoId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    PromocaoDTO editar(@PathVariable("id") long id, @PathVariable("promocaoId") long promocaoId,
            @RequestBody PromocaoDTO.Edicao dados) {
        validarId(id, "id");
        validarId(promocaoId, "promocaoId");
        return service.editar(id, promocaoId, dados);
    }

    @PutMapping(path = "/{promocaoId}/estado", consumes = MediaType.APPLICATION_JSON_VALUE)
    PromocaoDTO atualizarEstado(@PathVariable("id") long id, @PathVariable("promocaoId") long promocaoId,
            @RequestBody PromocaoDTO.Estado estado) {
        validarId(id, "id");
        validarId(promocaoId, "promocaoId");
        return service.atualizarEstado(id, promocaoId, estado);
    }

    @ExceptionHandler(PromocaoService.Falha.class)
    ResponseEntity<PromocaoDTO.Erro> falha(PromocaoService.Falha erro) {
        return ResponseEntity.status(erro.status).body(new PromocaoDTO.Erro(erro.codigo, erro.getMessage()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<PromocaoDTO.Erro> corpoInvalido() {
        return ResponseEntity.badRequest().body(new PromocaoDTO.Erro("ENTRADA_INVALIDA", "Corpo da requisição inválido."));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<PromocaoDTO.Erro> tipoInvalido(MethodArgumentTypeMismatchException erro) {
        return falha(parametroInvalido(erro.getName()));
    }

    private static void validarId(long id, String parametro) {
        if (id <= 0) {
            throw parametroInvalido(parametro);
        }
    }

    private static int inteiro(String valor, int padrao, int minimo, int maximo, String parametro) {
        if (valor == null) {
            return padrao;
        }
        int numero;
        try {
            numero = Integer.parseInt(valor);
        } catch (NumberFormatException erro) {
            throw parametroInvalido(parametro);
        }
        if (numero < minimo || numero > maximo) {
            throw parametroInvalido(parametro);
        }
        return numero;
    }

    private static PromocaoService.Falha parametroInvalido(String parametro) {
        return new PromocaoService.Falha(HttpStatus.BAD_REQUEST, "PARAMETRO_INVALIDO",
                "Parâmetro inválido: " + parametro + ".");
    }
}
