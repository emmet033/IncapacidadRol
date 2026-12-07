package com.servidor.incapacidadrol;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerToggleSprintEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

public class IncapacidadRol extends JavaPlugin implements Listener, CommandExecutor {

    private int duracionMinutos;
    private boolean autoActivado;
    private double danoMinimo;
    private double probabilidad;

    private int nivelLentitud;
    private int nivelFatiga;
    private boolean bloquearAtaque;
    private boolean bloquearCorrer;

    // Guardan la marca de tiempo (ms) en la que expira la lesión
    private final Map<UUID, Long> brazoIncapacitado = new HashMap<>();
    private final Map<UUID, Long> piernaIncapacitada = new HashMap<>();
    // Jugadores inmunes por comando
    private final Set<UUID> jugadoresInmunes = new HashSet<>();

    private File archivoDatos;
    private FileConfiguration configDatos;
    private final Random random = new Random();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        cargarConfiguracion();
        cargarDatos();

        Bukkit.getPluginManager().registerEvents(this, this);
        if (getCommand("lesion") != null) getCommand("lesion").setExecutor(this);
        if (getCommand("lesionreload") != null) getCommand("lesionreload").setExecutor(this);

        // Revisar cada 2 segundos (40 ticks) para aplicar efectos y limpiar lesiones expiradas
        new BukkitRunnable() {
            @Override
            public void run() {
                long ahora = System.currentTimeMillis();

                for (Player jugador : Bukkit.getOnlinePlayers()) {
                    if (esInmune(jugador)) continue;

                    UUID uuid = jugador.getUniqueId();

                    if (tieneBrazoIncapacitado(uuid, ahora)) {
                        jugador.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_DIGGING, 60, nivelFatiga, true, false));
                    }

                    if (tienePiernaIncapacitada(uuid, ahora)) {
                        jugador.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 60, nivelLentitud, true, false));
                        if (bloquearCorrer && jugador.isSprinting()) {
                            jugador.setSprinting(false);
                        }
                    }
                }
            }
        }.runTaskTimer(this, 20L, 40L);

        getLogger().info("IncapacidadRol activado correctamente.");
    }

    @Override
    public void onDisable() {
        guardarDatos();
    }

    public void cargarConfiguracion() {
        reloadConfig();
        this.duracionMinutos = getConfig().getInt("duracion-minutos", 240);
        this.autoActivado = getConfig().getBoolean("lesion-automatica.activado", true);
        this.danoMinimo = getConfig().getDouble("lesion-automatica.dano-minimo", 10.0);
        this.probabilidad = getConfig().getDouble("lesion-automatica.probabilidad", 0.25);

        this.nivelLentitud = getConfig().getInt("penalizaciones.nivel-lentitud-pierna", 2);
        this.nivelFatiga = getConfig().getInt("penalizaciones.nivel-fatiga-brazo", 2);
        this.bloquearAtaque = getConfig().getBoolean("penalizaciones.bloquear-ataque-brazo", true);
        this.bloquearCorrer = getConfig().getBoolean("penalizaciones.bloquear-correr-pierna", true);
    }

    public boolean esInmune(Player jugador) {
        return jugadoresInmunes.contains(jugador.getUniqueId()) || jugador.hasPermission("incapacidadrol.inmune");
    }

    // Gestión de lesiones
    private boolean tieneBrazoIncapacitado(UUID uuid, long ahora) {
        if (jugadoresInmunes.contains(uuid)) return false;
        if (!brazoIncapacitado.containsKey(uuid)) return false;
        if (ahora >= brazoIncapacitado.get(uuid)) {
            brazoIncapacitado.remove(uuid);
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) p.sendMessage(ChatColor.GREEN + "Tu brazo se ha recuperado por completo.");
            guardarDatos();
            return false;
        }
        return true;
    }

    private boolean tienePiernaIncapacitada(UUID uuid, long ahora) {
        if (jugadoresInmunes.contains(uuid)) return false;
        if (!piernaIncapacitada.containsKey(uuid)) return false;
        if (ahora >= piernaIncapacitada.get(uuid)) {
            piernaIncapacitada.remove(uuid);
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) p.sendMessage(ChatColor.GREEN + "Tu pierna se ha recuperado por completo.");
            guardarDatos();
            return false;
        }
        return true;
    }

    public void aplicarLesion(Player jugador, String tipo) {
        if (esInmune(jugador)) return;

        long expira = System.currentTimeMillis() + (duracionMinutos * 60L * 1000L);
        UUID uuid = jugador.getUniqueId();

        if (tipo.equalsIgnoreCase("brazo")) {
            brazoIncapacitado.put(uuid, expira);
            jugador.sendMessage(ChatColor.DARK_RED + "¡Has sufrido una lesión grave en el brazo! Estará incapacitado durante " + duracionMinutos + " minutos.");
        } else if (tipo.equalsIgnoreCase("pierna")) {
            piernaIncapacitada.put(uuid, expira);
            jugador.sendMessage(ChatColor.DARK_RED + "¡Has sufrido una lesión grave en la pierna! Estará incapacitada durante " + duracionMinutos + " minutos.");
        }

        jugador.playSound(jugador.getLocation(), Sound.ENTITY_SKELETON_HURT, 1.0f, 0.6f);
        guardarDatos();
    }

    // Eventos de penalización
    @EventHandler
    public void alCorrer(PlayerToggleSprintEvent event) {
        if (bloquearCorrer && event.isSprinting()) {
            Player jugador = event.getPlayer();
            if (esInmune(jugador)) return;
            if (tienePiernaIncapacitada(jugador.getUniqueId(), System.currentTimeMillis())) {
                event.setCancelled(true);
                jugador.sendMessage(ChatColor.RED + "No puedes correr con la pierna incapacitada.");
            }
        }
    }

    @EventHandler
    public void alAtacar(EntityDamageByEntityEvent event) {
        if (bloquearAtaque && event.getDamager() instanceof Player) {
            Player atacante = (Player) event.getDamager();
            if (esInmune(atacante)) return;
            if (tieneBrazoIncapacitado(atacante.getUniqueId(), System.currentTimeMillis())) {
                event.setCancelled(true);
                atacante.sendMessage(ChatColor.RED + "No puedes atacar con el brazo incapacitado.");
            }
        }
    }

    @EventHandler
    public void alRomperBloque(BlockBreakEvent event) {
        if (bloquearAtaque) {
            Player jugador = event.getPlayer();
            if (esInmune(jugador)) return;
            if (tieneBrazoIncapacitado(jugador.getUniqueId(), System.currentTimeMillis())) {
                event.setCancelled(true);
                jugador.sendMessage(ChatColor.RED + "No tienes fuerza en el brazo para picar o talar.");
            }
        }
    }

    @EventHandler
    public void alUsarItem(PlayerInteractEvent event) {
        if (bloquearAtaque) {
            Player jugador = event.getPlayer();
            if (esInmune(jugador)) return;
            if (tieneBrazoIncapacitado(jugador.getUniqueId(), System.currentTimeMillis())) {
                if (event.getItem() != null && (event.getItem().getType().name().contains("BOW") ||
                    event.getItem().getType().name().contains("SHIELD"))) {
                    event.setCancelled(true);
                    jugador.sendMessage(ChatColor.RED + "No puedes usar armas o escudos con el brazo incapacitado.");
                }
            }
        }
    }

    // Lesión automática por daño grave
    @EventHandler
    public void alRecibirDano(EntityDamageEvent event) {
        if (!autoActivado || !(event.getEntity() instanceof Player)) return;

        Player jugador = (Player) event.getEntity();
        if (esInmune(jugador)) return;

        if (event.getFinalDamage() >= danoMinimo && random.nextDouble() <= probabilidad) {
            if (event.getCause() == EntityDamageEvent.DamageCause.FALL) {
                if (!tienePiernaIncapacitada(jugador.getUniqueId(), System.currentTimeMillis())) {
                    aplicarLesion(jugador, "pierna");
                }
            } else {
                String elegido = random.nextBoolean() ? "brazo" : "pierna";
                if (elegido.equals("brazo") && !tieneBrazoIncapacitado(jugador.getUniqueId(), System.currentTimeMillis())) {
                    aplicarLesion(jugador, "brazo");
                } else if (elegido.equals("pierna") && !tienePiernaIncapacitada(jugador.getUniqueId(), System.currentTimeMillis())) {
                    aplicarLesion(jugador, "pierna");
                }
            }
        }
    }

    // Comandos
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (command.getName().equalsIgnoreCase("lesionreload")) {
            cargarConfiguracion();
            sender.sendMessage(ChatColor.GREEN + "[IncapacidadRol] Configuración recargada.");
            return true;
        }

        if (command.getName().equalsIgnoreCase("lesion")) {
            if (args.length == 0 || args[0].equalsIgnoreCase("estado")) {
                Player objetivo = (args.length >= 2) ? Bukkit.getPlayer(args[1]) : (sender instanceof Player ? (Player) sender : null);
                if (objetivo == null) {
                    sender.sendMessage(ChatColor.RED + "Especifica un jugador en línea.");
                    return true;
                }
                mostrarEstado(sender, objetivo);
                return true;
            }

            if (!sender.hasPermission("incapacidadrol.admin")) {
                sender.sendMessage(ChatColor.RED + "No tienes permiso para usar este subcomando.");
                return true;
            }

            if (args.length >= 2 && args[0].equalsIgnoreCase("inmune")) {
                Player objetivo = Bukkit.getPlayer(args[1]);
                if (objetivo == null) {
                    sender.sendMessage(ChatColor.RED + "Jugador no encontrado.");
                    return true;
                }

                UUID uuid = objetivo.getUniqueId();
                if (jugadoresInmunes.contains(uuid)) {
                    jugadoresInmunes.remove(uuid);
                    guardarDatos();
                    sender.sendMessage(ChatColor.YELLOW + "Inmunidad a lesiones DESACTIVADA para " + objetivo.getName() + ".");
                    objetivo.sendMessage(ChatColor.YELLOW + "Ya no eres inmune a las incapacidades físicas.");
                } else {
                    jugadoresInmunes.add(uuid);
                    // Limpiar cualquier lesión activa que tuviera
                    brazoIncapacitado.remove(uuid);
                    piernaIncapacitada.remove(uuid);
                    guardarDatos();
                    sender.sendMessage(ChatColor.GREEN + "Inmunidad a lesiones ACTIVADA para " + objetivo.getName() + ".");
                    objetivo.sendMessage(ChatColor.GREEN + "Ahora eres inmune a las incapacidades físicas.");
                }
                return true;
            }

            if (args.length >= 3 && args[0].equalsIgnoreCase("aplicar")) {
                Player objetivo = Bukkit.getPlayer(args[1]);
                if (objetivo == null) {
                    sender.sendMessage(ChatColor.RED + "Jugador no encontrado.");
                    return true;
                }
                if (esInmune(objetivo)) {
                    sender.sendMessage(ChatColor.YELLOW + objetivo.getName() + " es inmune a las lesiones.");
                    return true;
                }
                String parte = args[2].toLowerCase();
                if (!parte.equals("brazo") && !parte.equals("pierna")) {
                    sender.sendMessage(ChatColor.RED + "Usa 'brazo' o 'pierna'.");
                    return true;
                }
                aplicarLesion(objetivo, parte);
                sender.sendMessage(ChatColor.GREEN + "Lesión de " + parte + " aplicada a " + objetivo.getName() + ".");
                return true;
            }

            if (args.length >= 2 && args[0].equalsIgnoreCase("curar")) {
                Player objetivo = Bukkit.getPlayer(args[1]);
                if (objetivo == null) {
                    sender.sendMessage(ChatColor.RED + "Jugador no encontrado.");
                    return true;
                }
                brazoIncapacitado.remove(objetivo.getUniqueId());
                piernaIncapacitada.remove(objetivo.getUniqueId());
                guardarDatos();
                objetivo.sendMessage(ChatColor.GREEN + "Tus lesiones han sido curadas.");
                sender.sendMessage(ChatColor.GREEN + "Has curado todas las lesiones de " + objetivo.getName() + ".");
                return true;
            }

            sender.sendMessage(ChatColor.YELLOW + "Uso: /lesion <aplicar|curar|estado|inmune> <jugador> [brazo|pierna]");
            return true;
        }

        return false;
    }

    private void mostrarEstado(CommandSender sender, Player objetivo) {
        long ahora = System.currentTimeMillis();
        UUID uuid = objetivo.getUniqueId();

        sender.sendMessage(ChatColor.GOLD + "=== Estado Médico de " + objetivo.getName() + " ===");
        if (esInmune(objetivo)) {
            sender.sendMessage(ChatColor.AQUA + "• Estado: Inmune a incapacidades");
            return;
        }

        if (tieneBrazoIncapacitado(uuid, ahora)) {
            long min = (brazoIncapacitado.get(uuid) - ahora) / 60000;
            sender.sendMessage(ChatColor.RED + "• Brazo: Incapacitado (" + min + " min restantes)");
        } else {
            sender.sendMessage(ChatColor.GREEN + "• Brazo: Sano");
        }

        if (tienePiernaIncapacitada(uuid, ahora)) {
            long min = (piernaIncapacitada.get(uuid) - ahora) / 60000;
            sender.sendMessage(ChatColor.RED + "• Pierna: Incapacitada (" + min + " min restantes)");
        } else {
            sender.sendMessage(ChatColor.GREEN + "• Pierna: Sana");
        }
    }

    // Persistencia en lesiones.yml
    private void cargarDatos() {
        archivoDatos = new File(getDataFolder(), "lesiones.yml");
        if (!archivoDatos.exists()) {
            try {
                getDataFolder().mkdirs();
                archivoDatos.createNewFile();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        configDatos = YamlConfiguration.loadConfiguration(archivoDatos);

        if (configDatos.contains("brazos")) {
            for (String key : configDatos.getConfigurationSection("brazos").getKeys(false)) {
                brazoIncapacitado.put(UUID.fromString(key), configDatos.getLong("brazos." + key));
            }
        }
        if (configDatos.contains("piernas")) {
            for (String key : configDatos.getConfigurationSection("piernas").getKeys(false)) {
                piernaIncapacitada.put(UUID.fromString(key), configDatos.getLong("piernas." + key));
            }
        }
        if (configDatos.contains("inmunes")) {
            for (String uuidStr : configDatos.getStringList("inmunes")) {
                jugadoresInmunes.add(UUID.fromString(uuidStr));
            }
        }
    }

    private void guardarDatos() {
        if (configDatos == null) return;
        configDatos.set("brazos", null);
        configDatos.set("piernas", null);
        configDatos.set("inmunes", null);

        for (Map.Entry<UUID, Long> entry : brazoIncapacitado.entrySet()) {
            configDatos.set("brazos." + entry.getKey().toString(), entry.getValue());
        }
        for (Map.Entry<UUID, Long> entry : piernaIncapacitada.entrySet()) {
            configDatos.set("piernas." + entry.getKey().toString(), entry.getValue());
        }

        List<String> listaInmunes = new ArrayList<>();
        for (UUID uuid : jugadoresInmunes) {
            listaInmunes.add(uuid.toString());
        }
        configDatos.set("inmunes", listaInmunes);

        try {
            configDatos.save(archivoDatos);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
