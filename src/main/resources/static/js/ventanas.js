/*
 * Ventanas propias para confirmar y avisar, en lugar de confirm() y alert() del navegador,
 * que solo dicen "Aceptar" y no se pueden adaptar.
 *
 * - Un formulario con data-confirmar="¿Seguro…?" pregunta antes de enviarse.
 *   data-boton-confirmar cambia el texto del botón (por ejemplo "Autorizar" o "Anular")
 *   y data-peligro="true" lo pinta en rojo.
 * - Un elemento con data-ventana-aviso se muestra como ventana al cargar la página
 *   (por ejemplo "Ingresa un dato válido"); data-titulo le pone título. Si trae una lista (<li>),
 *   cada renglón sale con su viñeta.
 * - Los avisos verdes (.aviso-exito, por ejemplo "Cerraste sesión correctamente") se desvanecen
 *   solos a los 5 segundos. Los rojos y los azules se quedan, porque piden hacer algo.
 */
(function () {
    'use strict';

    function abrir(opciones) {
        return new Promise(function (resolver) {
            const ventana = document.createElement('dialog');
            ventana.className = 'ventana';

            const titulo = document.createElement('h2');
            titulo.textContent = opciones.titulo || 'Confirmar';
            let mensaje;
            if (opciones.lista) {
                mensaje = document.createElement('ul');
                mensaje.className = 'ventana-lista';
                opciones.lista.forEach(function (texto) {
                    const renglon = document.createElement('li');
                    renglon.textContent = texto;
                    mensaje.appendChild(renglon);
                });
            } else {
                mensaje = document.createElement('p');
                mensaje.textContent = opciones.mensaje;
            }

            const botones = document.createElement('div');
            botones.className = 'botones';
            const aceptar = document.createElement('button');
            aceptar.type = 'button';
            aceptar.className = 'boton' + (opciones.peligro ? ' boton-peligro-lleno' : '');
            aceptar.textContent = opciones.aceptar || 'Aceptar';
            if (!opciones.soloAceptar) {
                const cancelar = document.createElement('button');
                cancelar.type = 'button';
                cancelar.className = 'boton boton-secundario';
                cancelar.textContent = 'Cancelar';
                cancelar.addEventListener('click', function () { cerrar(false); });
                botones.appendChild(cancelar);
            }
            aceptar.addEventListener('click', function () { cerrar(true); });
            botones.appendChild(aceptar);

            ventana.append(titulo, mensaje, botones);
            // Esc o clic fuera de la ventana = cancelar
            ventana.addEventListener('cancel', function (e) { e.preventDefault(); cerrar(false); });
            ventana.addEventListener('click', function (e) { if (e.target === ventana) { cerrar(false); } });
            document.body.appendChild(ventana);
            ventana.showModal();
            aceptar.focus();

            function cerrar(respuesta) {
                ventana.close();
                ventana.remove();
                resolver(respuesta);
            }
        });
    }

    document.addEventListener('submit', function (e) {
        const formulario = e.target;
        if (!formulario.matches('form[data-confirmar]') || formulario.dataset.confirmado) {
            return;
        }
        e.preventDefault();
        abrir({
            titulo: formulario.dataset.tituloConfirmar || 'Confirmar',
            mensaje: formulario.dataset.confirmar,
            aceptar: formulario.dataset.botonConfirmar || 'Aceptar',
            peligro: formulario.dataset.peligro === 'true'
        }).then(function (si) {
            if (si) {
                formulario.dataset.confirmado = 'si';
                formulario.submit();
            }
        });
    });

    const SEGUNDOS_AVISO_VERDE = 5;

    function desvanecer(aviso) {
        // Se fija la altura actual para que la animación cierre el hueco poco a poco
        aviso.style.maxHeight = aviso.scrollHeight + 'px';
        aviso.offsetHeight; // obliga al navegador a tomar esa altura antes de animar
        aviso.classList.add('aviso-saliendo');
        setTimeout(function () { aviso.remove(); }, 500);
    }

    document.addEventListener('DOMContentLoaded', function () {
        document.querySelectorAll('[data-ventana-aviso]').forEach(function (aviso) {
            const renglones = Array.from(aviso.querySelectorAll('li')).map(function (li) { return li.textContent.trim(); });
            abrir({
                titulo: aviso.dataset.titulo || 'Aviso',
                mensaje: aviso.textContent.trim(),
                lista: renglones.length ? renglones : null,
                soloAceptar: true
            });
        });
        document.querySelectorAll('.aviso-exito').forEach(function (aviso) {
            setTimeout(function () { desvanecer(aviso); }, SEGUNDOS_AVISO_VERDE * 1000);
        });
    });

    window.Ventanas = { abrir: abrir };
})();
