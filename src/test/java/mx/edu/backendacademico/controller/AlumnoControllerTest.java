package mx.edu.backendacademico.controller;

import mx.edu.backendacademico.exception.GlobalExceptionHandler;
import mx.edu.backendacademico.repository.AlumnoRepositoryEnMemoria;
import mx.edu.backendacademico.service.AlumnoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AlumnoControllerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        var repository = new AlumnoRepositoryEnMemoria();
        var service = new AlumnoService(repository);
        var controller = new AlumnoController(service);

        this.mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void rechazaMatriculaConEspaciosInternos() throws Exception {
        mockMvc.perform(post("/api/v1/alumnos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "matricula": "A 001",
                                  "nombre": "Ada Lovelace",
                                  "correo": "ada@universidad.mx"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"))
                .andExpect(jsonPath("$.campos[?(@.campo == 'matricula')]").exists());
    }

    @Test
    void aceptaMatriculaSinEspacios() throws Exception {
        mockMvc.perform(post("/api/v1/alumnos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "matricula": "A001",
                                  "nombre": "Ada Lovelace",
                                  "correo": "ada@universidad.mx"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.matricula").value("A001"));
    }
}
