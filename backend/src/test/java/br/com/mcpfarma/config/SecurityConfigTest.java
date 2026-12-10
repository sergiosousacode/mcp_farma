
package br.com.mcpfarma.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(PostgresTestConfiguration.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Isolated
class SecurityConfigTest {

    @MockitoBean(enforceOverride = true)
    private UserDetailsService userDetailsService;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void deveBloquearAcessoSemAutenticacao() throws Exception {
        mockMvc.perform(get("/api/v1/produtos"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void devePermitirAcessoAutenticado() throws Exception {
        mockMvc.perform(get("/api/v1/produtos"))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void deveBloquearCatalogoPublico() throws Exception {
        mockMvc.perform(get("/api/v1/catalogo-publico/produtos"))
                .andExpect(status().isForbidden());
    }


    @Test
    @WithMockUser(username = "operador", roles = "USER")
    void deveBloquearUsuarioSemPermissaoDeAdministrador()
            throws Exception {

        mockMvc.perform(get("/api/v1/produtos"))
                .andExpect(status().isForbidden());
    }


    
@Test
void deveExigirAutenticacaoNoMcp() throws Exception {
    mockMvc.perform(post("/api/v1/mcp")
            .contentType("application/json")
            .content("{}"))
            .andExpect(status().isUnauthorized());
}

@Test
@WithMockUser(username = "operador", roles = "USER")
void deveBloquearMcpParaUsuarioSemPermissao() throws Exception {
    mockMvc.perform(post("/api/v1/mcp")
            .contentType("application/json")
            .content("{}"))
            .andExpect(status().isForbidden());
}




}
