package br.com.mcpfarma.drogaria;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping(DrogariaController.ROTA)
class DrogariaController {

    static final String ROTA = "/api/v1/drogaria";

    private final DrogariaService service;

    DrogariaController(DrogariaService service) {
        this.service = service;
    }

    @GetMapping
    ResponseEntity<DrogariaRespostaDTO> buscar() {
        return ResponseEntity.of(service.buscar().map(DrogariaRespostaDTO::de));
    }

    @PutMapping
    ResponseEntity<DrogariaRespostaDTO> salvar(@Valid @RequestBody DrogariaEntradaDTO entrada) {
        var resultado = service.salvar(entrada);
        var cadastro = DrogariaRespostaDTO.de(resultado.drogaria());
        if (resultado.criado()) {
            return ResponseEntity.created(URI.create(ROTA)).body(cadastro);
        }
        return ResponseEntity.ok(cadastro);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErroValidacao> camposInvalidos(MethodArgumentNotValidException erro) {
        var campos = erro.getBindingResult().getFieldErrors().stream()
                .map(campo -> campo.getField())
                .distinct()
                .sorted()
                .toList();
        return ResponseEntity.badRequest().body(new ErroValidacao("Campos inválidos.", campos));
    }

    @ExceptionHandler(DrogariaService.CampoInvalido.class)
    ResponseEntity<ErroValidacao> campoInvalido(DrogariaService.CampoInvalido erro) {
        return ResponseEntity.badRequest()
                .body(new ErroValidacao("Campos inválidos.", List.of(erro.campo())));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErroValidacao> corpoInvalido() {
        return ResponseEntity.badRequest().body(new ErroValidacao("Corpo da requisição inválido.", List.of()));
    }

    record ErroValidacao(String mensagem, List<String> campos) {
    }
}
