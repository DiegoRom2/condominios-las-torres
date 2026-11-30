package mx.unam.aragon.tsp.lastorres.condominios.services;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.task.ThreadPoolTaskExecutorCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Tareas en segundo plano (@Async), por ahora solo los avisos de llegada.
 *
 * El tamaño del grupo de hilos y de la fila se configura en application.properties
 * (spring.task.execution.pool.*): pocos hilos, para cuidar los 512 MB de Render.
 */
@Configuration
@EnableAsync
public class ConfiguracionTareas {

    private static final Logger log = LoggerFactory.getLogger(ConfiguracionTareas.class);

    /**
     * Si la fila se llena (más de 100 avisos esperando), el aviso nuevo se descarta y se anota
     * en el log. Sin esto, el error le llegaría al guardia aunque la entrada ya se guardó.
     */
    @Bean
    public ThreadPoolTaskExecutorCustomizer descartarSiLaFilaEstaLlena() {
        return ejecutor -> ejecutor.setRejectedExecutionHandler((tarea, pool) ->
                log.warn("Fila de tareas llena: se descartó un aviso por correo"));
    }
}
