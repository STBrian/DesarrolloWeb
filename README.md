# Explicación reto U05

Se agregó el filtro opcional por `estatus` en el endpoint `GET /api/v1/alumnos` de colección, conservando el contrato original cuando no se envía el parámetro y filtrando mediante un `Stream` de Java sin modificar el repositorio en memoria.

## 1. Filtro opcional en el controlador y servicio

En `src/main/java/mx/edu/backendacademico/controller/AlumnoController.java`:

```java
// GET consulta sin solicitar cambios de estado de negocio; permite filtrar opcionalmente por estatus.
@GetMapping
public List<AlumnoResponse> listar(@RequestParam(required = false) EstatusAlumno estatus) {
    return service.listar(estatus).stream()
            .filter(alumno -> estatus == null || alumno.estatus() == estatus)
            .map(AlumnoMapper::toResponse)
            .toList();
}
```

Y en `src/main/java/mx/edu/backendacademico/service/AlumnoService.java` (conservando también la sobrecarga `listar()` sin argumentos):

```java
public List<Alumno> listar(EstatusAlumno estatus) {
    // Filtra con un Stream sobre la lista en memoria sin modificar el repositorio.
    return repository.buscarTodos().stream()
            .filter(alumno -> estatus == null || alumno.estatus() == estatus)
            .toList();
}
```

- **Conservación del contrato cuando no se envía el filtro**: Al declarar `@RequestParam(required = false) EstatusAlumno estatus`, cuando el cliente realiza `GET /api/v1/alumnos` sin query string, `estatus` recibe `null`, el predicado `estatus == null || alumno.estatus() == estatus` evalúa a `true` para todos los elementos y se devuelve la lista completa de `AlumnoResponse` con código `200 OK`.
- **Uso de Stream sin modificar el repositorio**: `repository.buscarTodos()` entrega una copia inmutable (`List.copyOf(datos.values())`) y la tubería `.stream().filter(...).toList()` produce una nueva lista filtrada sin mutar el mapa interno del repositorio.

## 2. Verificación de que consultar no modifica el repositorio

Se agregó la prueba `filtrarPorEstatusConservaContratoYNoModificaElRepositorio` en `src/test/java/mx/edu/backendacademico/domain/AlumnoTest.java`:

```java
@Test void filtrarPorEstatusConservaContratoYNoModificaElRepositorio() {
    var repositorio = new AlumnoRepositoryEnMemoria();
    var activo = repositorio.guardar(new Alumno(null, "A001", "Ada Lovelace", "ada@universidad.mx", EstatusAlumno.ACTIVO));
    var baja = repositorio.guardar(new Alumno(null, "A002", "Alan Turing", "alan@universidad.mx", EstatusAlumno.BAJA));
    var instantaneaInicial = repositorio.buscarTodos();

    var service = new AlumnoService(repositorio);
    var controller = new AlumnoController(service);

    var sinFiltro = controller.listar(null);
    var soloActivos = controller.listar(EstatusAlumno.ACTIVO);
    var soloBajas = controller.listar(EstatusAlumno.BAJA);

    assertEquals(2, sinFiltro.size());
    assertEquals(1, soloActivos.size());
    assertEquals(activo.id(), soloActivos.getFirst().id());
    assertEquals(EstatusAlumno.ACTIVO, soloActivos.getFirst().estatus());
    assertEquals(1, soloBajas.size());
    assertEquals(baja.id(), soloBajas.getFirst().id());
    assertEquals(EstatusAlumno.BAJA, soloBajas.getFirst().estatus());
    assertEquals(instantaneaInicial, repositorio.buscarTodos());
}
```

## 3. Las tres peticiones HTTP y sus resultados esperados

Suponiendo que en el repositorio existen dos alumnos registrados (por ejemplo, `id=1` con matrícula `A001` en estatus `ACTIVO` y `id=2` con matrícula `A002` en estatus `BAJA`; o tras crear a Ada Lovelace con `POST /api/v1/alumnos` que inicia en `ACTIVO`):

### Petición 1: Sin filtro
```http
GET http://localhost:8080/api/v1/alumnos
Accept: application/json
```
- **Resultado esperado (`200 OK`)**: Devuelve todos los alumnos registrados en el repositorio sin importar su estatus, conservando el contrato original de la colección.
```json
[
  {
    "id": 1,
    "matricula": "A001",
    "nombre": "Ada Lovelace",
    "correo": "ada@universidad.mx",
    "estatus": "ACTIVO"
  },
  {
    "id": 2,
    "matricula": "A002",
    "nombre": "Alan Turing",
    "correo": "alan@universidad.mx",
    "estatus": "BAJA"
  }
]
```

### Petición 2: Filtro `ACTIVO`
```http
GET http://localhost:8080/api/v1/alumnos?estatus=ACTIVO
Accept: application/json
```
- **Resultado esperado (`200 OK`)**: El `Stream` filtra la colección en memoria y devuelve únicamente los alumnos cuyo estatus es `ACTIVO`. Los alumnos con estatus `BAJA` no se incluyen en la respuesta, pero siguen almacenados en el repositorio.
```json
[
  {
    "id": 1,
    "matricula": "A001",
    "nombre": "Ada Lovelace",
    "correo": "ada@universidad.mx",
    "estatus": "ACTIVO"
  }
]
```

### Petición 3: Filtro `BAJA`
```http
GET http://localhost:8080/api/v1/alumnos?estatus=BAJA
Accept: application/json
```
- **Resultado esperado (`200 OK`)**: Devuelve únicamente los alumnos cuyo estatus es `BAJA` (si aún no hay alumnos dados de baja, devuelve un arreglo JSON vacío `[]` con código `200 OK`), sin eliminar ni alterar los registros `ACTIVO` en el repositorio.
```json
[
  {
    "id": 2,
    "matricula": "A002",
    "nombre": "Alan Turing",
    "correo": "alan@universidad.mx",
    "estatus": "BAJA"
  }
]
```

Nota: El repositorio se encuentra en la rama `retoU5` correspondiente al reto de la unidad 05. Para revisar la solución base de la unidad es necesario cambiar a la rama `main`.
