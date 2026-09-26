# Explicación del Reto U01
Esta rama del repositorio contiene el código correspondiente al reto solicitado.

Los cambios se encuentran en src/resources/appliaction.properties.

El cambio solicitado fue cambiar el puerto de la aplicación de 8080 a 8081, para lo cuál se modificó el parámetro `server.port` dentro de ese archivo de `8080` a `8081`.

**¿Por qué se puede cambiar el puerto de la aplicación sin recompilar el programa?**

Esto se debe a que se permite cambiar mediante un archivo de configuración externo fuera del código del programa. Esto permite cambiar parámetros como el puerto de la aplicación directamente desde un archivo externo sin tener que recompilar todo el código.
Esto es una arquitectura muy flexible porque permite separar ajutes del código. De manera que parámetros de ejecución se puedan cambiar sin la necesidad de una recompilación.