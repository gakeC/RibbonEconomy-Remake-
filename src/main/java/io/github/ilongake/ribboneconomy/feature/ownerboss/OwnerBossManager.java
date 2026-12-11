package io.github.ilongake.ribboneconomy.feature.ownerboss;

import io.github.ilongake.ribboneconomy.feature.party.PartyManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * ワールドオーナーボスダンジョンの進行管理（セッションは同時1つまで）
 *
 * 流れ：挑戦 → ボス承認 → 前層ステージ1〜4（裏でボスのアイテム蓄積）
 *      → ボス部屋突入でボスの所持品入れ替え → ボス準備完了 → 対戦 → 結果 → 両者承認で再戦
 *
 * パーティ（ビルド）対応：
 * ・挑戦状はリーダーが送り、オンラインメンバー全員が参加する
 * ・パーティ戦で死ぬとアイテムをロストする（ソロはロストなし）
 * ・メンバーが全滅したら敗北。誰か1人でも生き残ってボスを倒せば勝利
 */
public class OwnerBossManager implements CommandExecutor, Listener {

    private enum State { IDLE, WAITING_ACCEPT, PREFLOOR, BOSS_PREP, BATTLE, FINISHED }

    private final JavaPlugin plugin;
    private final OwnerBossFeature feature;
    private final PartyManager party;
    private final SyoveRemnant remnant;

    private State state = State.IDLE;

    private final List<UUID> challengers = new ArrayList<>();
    private final Set<UUID> aliveChallengers = new HashSet<>();
    private UUID bossId;
    private int difficulty = 1;
    private boolean partyMode = false;

    private final Map<UUID, Location> returns = new HashMap<>();
    private Location bossReturn;

    // ボスの蓄積
    private int elapsed = 0;
    private int gearGranted = 0;
    private boolean maceGranted = false;
    private final List<ItemStack> stock = new ArrayList<>();
    private boolean swapped = false;

    // 前層（ステージ制：1ゾンビ→2スケルトン→3くも→4エンダーマン、各 stage-count 体）
    private int stage = 1;
    private boolean stageActive = false;
    private int spawnToken = 0;
    private boolean registering = false;
    private final Set<UUID> aliveMobs = new HashSet<>();
    private boolean stagesDone = false;

    // 待ち時間・再戦
    private long waitDeadline = 0;
    private UUID sessionLeaderId;
    private Boolean bossRematch;
    private Boolean challengerRematch;
    private long rematchDeadline = 0;

    public OwnerBossManager(JavaPlugin plugin, OwnerBossFeature feature, PartyManager party) {
        this.plugin = plugin;
        this.feature = feature;
        this.party = party;
        this.remnant = new SyoveRemnant(plugin);
    }

    public void startTicker() {
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, 20L);
    }

    // =========================
    // コマンド
    // =========================

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "dungeon" -> handleChallenge(sender, args);
            case "accept" -> handleAccept(sender);
            case "deny" -> handleDeny(sender);
            case "ready" -> handleReady(sender);
            case "continue" -> handleRematchVote(sender, true);
            case "decline" -> handleRematchVote(sender, false);
            case "cancel" -> handleCancel(sender);
            case "setspawn" -> handleSetSpawn(sender, args);
            case "setroom" -> handleSetRoom(sender, args);
            case "setarea" -> handleSetArea(sender, args);
            default -> sendHelp(sender);
        }

        return true;
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage("§6===== Syove ダンジョン =====");
        sender.sendMessage("§e/syovu dungeon <1-4> §7… オーナーに挑戦状を送る（パーティ時はリーダーのみ）");
        sender.sendMessage("§e/syovu accept / deny §7… ボス側：挑戦の承認・拒否");
        sender.sendMessage("§e/syovu ready §7… ボス側：準備完了で対戦開始");
        sender.sendMessage("§e/syovu continue / decline §7… 再戦するかどうか");
        sender.sendMessage("§e/syovu cancel §7… 挑戦・セッションの中止");
        if (sender.isOp()) {
            sender.sendMessage("§e/syovu setspawn <start|boss|prefloor> §7… 今いる場所をスポーン地点に登録（OP）");
            sender.sendMessage("§e/syovu setroom <pos1|pos2> §7… 今いる場所をボス部屋の角に登録（OP）");
            sender.sendMessage("§e/syovu setroom <x1> <y1> <z1> <x2> <y2> <z2> §7… 座標でボス部屋の範囲を指定（OP）");
            sender.sendMessage("§e/syovu setarea <pos1|pos2> §7… 今いる場所を前層エリアの角に登録（OP）");
        }
    }

    private void handleChallenge(CommandSender sender, String[] args) {

        if (!(sender instanceof Player leader)) {
            sender.sendMessage("プレイヤー専用です。");
            return;
        }

        if (args.length < 2) {
            sender.sendMessage("§c使い方: /syovu dungeon <1-4>");
            return;
        }

        int level;

        try {
            level = Integer.parseInt(args[1]);
        } catch (NumberFormatException e) {
            sender.sendMessage("§c難易度は1〜4の数字で指定してください。");
            return;
        }

        if (level < 1 || level > 4) {
            sender.sendMessage("§c難易度は1〜4です。");
            return;
        }

        if (state != State.IDLE) {
            sender.sendMessage("§c今は別の挑戦が進行中です。");
            return;
        }

        // パーティ時はリーダーのみが送れる
        if (party.inParty(leader.getUniqueId()) && !party.isLeader(leader.getUniqueId())) {
            sender.sendMessage("§c挑戦状を送れるのはパーティのリーダーだけです。");
            return;
        }

        Player boss = findBossPlayer();

        if (boss == null) {
            sender.sendMessage("§cボスはオフラインです。");
            return;
        }

        if (boss.getUniqueId().equals(leader.getUniqueId())) {
            sender.sendMessage("§c自分には挑戦できません。");
            return;
        }

        if (feature.locationOf("start") == null || feature.locationOf("boss") == null) {
            sender.sendMessage("§cダンジョンの場所がまだ設定されていません（OPに連絡してください）。");
            return;
        }

        // 参加者＝パーティのオンラインメンバー全員（ソロなら自分だけ）
        challengers.clear();
        for (UUID memberId : party.membersOf(leader.getUniqueId())) {
            Player member = Bukkit.getPlayer(memberId);
            if (member != null) {
                challengers.add(memberId);
            }
        }
        partyMode = challengers.size() > 1;

        sessionLeaderId = leader.getUniqueId();
        bossId = boss.getUniqueId();
        difficulty = level;
        state = State.WAITING_ACCEPT;
        waitDeadline = System.currentTimeMillis() + 60_000;

        for (UUID memberId : challengers) {
            Player member = Bukkit.getPlayer(memberId);
            if (member != null) {
                member.sendMessage("§aオーナーに挑戦状を送りました（難易度Lv" + level
                        + (partyMode ? "、パーティ戦" : "") + "）。承認を待っています…");
            }
        }

        boss.sendMessage("§6§l【挑戦状】§r§e " + leader.getName()
                + (partyMode ? " のパーティ（" + challengers.size() + "人）" : "")
                + " が難易度Lv" + level + " で挑戦してきました！（60秒以内に回答）");
        boss.sendMessage(
                Component.text("[承認する] ", NamedTextColor.GREEN)
                        .clickEvent(ClickEvent.runCommand("/syovu accept"))
                        .append(Component.text("[拒否する]", NamedTextColor.RED)
                                .clickEvent(ClickEvent.runCommand("/syovu deny")))
        );
    }

    private void handleAccept(CommandSender sender) {

        if (!isBoss(sender) || state != State.WAITING_ACCEPT) {
            return;
        }

        Player boss = Bukkit.getPlayer(bossId);

        if (boss == null || challengers.isEmpty()) {
            resetSession();
            return;
        }

        returns.clear();

        for (UUID memberId : challengers) {
            Player member = Bukkit.getPlayer(memberId);
            if (member != null) {
                returns.put(memberId, member.getLocation().clone());
                member.teleport(feature.locationOf("start"));
                member.sendMessage("§a挑戦が承認されました！前層を突破してボス部屋へ向かってください。"
                        + (partyMode ? "§c（パーティ戦：死ぬとアイテムをロストします）" : ""));
            }
        }
        aliveChallengers.clear();
        aliveChallengers.addAll(challengers);

        boss.sendMessage("§a承認しました。挑戦者が前層を攻略する間、裏であなたのアイテムが蓄積されます。挑戦者がボス部屋に入った時点で、あなたもボス部屋へ転送されます。");

        resetRun();
        state = State.PREFLOOR;
        spawnStage();
    }

    private void handleDeny(CommandSender sender) {

        if (!isBoss(sender) || state != State.WAITING_ACCEPT) {
            return;
        }

        for (UUID memberId : challengers) {
            Player member = Bukkit.getPlayer(memberId);
            if (member != null) {
                member.sendMessage("§c挑戦は拒否されました。");
            }
        }

        sender.sendMessage("§7挑戦を拒否しました。");
        resetSession();
    }

    private void handleReady(CommandSender sender) {

        if (!isBoss(sender) || state != State.BOSS_PREP) {
            return;
        }

        state = State.BATTLE;

        Player boss = Bukkit.getPlayer(bossId);
        if (boss != null) {
            boss.sendMessage("§c§l対戦開始！");
        }

        for (UUID memberId : aliveChallengers) {
            Player member = Bukkit.getPlayer(memberId);
            if (member != null) {
                member.sendMessage("§c§lボスが準備を終えた。対戦開始！");
                member.sendTitle("§c§lBOSS BATTLE", "§eワールドオーナーを倒せ！", 10, 40, 10);
            }
        }
    }

    private void handleRematchVote(CommandSender sender, boolean yes) {

        if (!(sender instanceof Player player) || state != State.FINISHED) {
            return;
        }

        UUID id = player.getUniqueId();
        boolean isBossSide = id.equals(bossId);
        boolean isChallengerSide = id.equals(sessionLeaderId);

        if (!isBossSide && !isChallengerSide) {
            if (challengers.contains(id)) {
                player.sendMessage("§7再戦の回答はリーダーが代表します。");
            }
            return;
        }

        // 回答を記録するだけ。両陣営そろうまで結果は確定しない
        if (isBossSide) {
            bossRematch = yes;
        } else {
            challengerRematch = yes;
        }
        player.sendMessage("§a回答を記録しました（" + (yes ? "続ける" : "やめる")
                + "）。相手陣営の回答を待っています…");

        if (bossRematch != null && challengerRematch != null) {
            if (bossRematch && challengerRematch) {
                startRematch();
            } else {
                broadcastToSession("§7再戦は見送られました。");
                endSessionFully();
            }
        }
    }


    private void handleCancel(CommandSender sender) {

        if (state == State.IDLE) {
            return;
        }

        boolean allowed = sender.isOp()
                || (sender instanceof Player p
                && (p.getUniqueId().equals(bossId) || challengers.contains(p.getUniqueId())));

        if (allowed) {
            broadcastToSession("§c挑戦は中止されました。");
            endSessionFully();
        }
    }

    private void handleSetSpawn(CommandSender sender, String[] args) {

        if (!sender.isOp() || !(sender instanceof Player player)) {
            sender.sendMessage("§cOPのプレイヤー専用です。");
            return;
        }

        if (args.length < 2
                || !(args[1].equalsIgnoreCase("start") || args[1].equalsIgnoreCase("boss")
                || args[1].equalsIgnoreCase("prefloor"))) {
            sender.sendMessage("§c使い方: /syovu setspawn <start|boss|prefloor>");
            return;
        }

        feature.saveLocation(args[1].toLowerCase(), player.getLocation());
        sender.sendMessage("§aスポーン地点「" + args[1].toLowerCase() + "」を今の場所に登録しました。");
    }

    private void handleSetRoom(CommandSender sender, String[] args) {

        if (!sender.isOp() || !(sender instanceof Player player)) {
            sender.sendMessage("§cOPのプレイヤー専用です。");
            return;
        }

        if (args.length == 2
                && (args[1].equalsIgnoreCase("pos1") || args[1].equalsIgnoreCase("pos2"))) {
            feature.saveRoomCorner("room-" + args[1].toLowerCase(), player.getLocation());
            sender.sendMessage("§aボス部屋の角「" + args[1].toLowerCase() + "」を今の場所に登録しました。");
            return;
        }

        if (args.length == 7) {
            try {
                double x1 = Double.parseDouble(args[1]);
                double y1 = Double.parseDouble(args[2]);
                double z1 = Double.parseDouble(args[3]);
                double x2 = Double.parseDouble(args[4]);
                double y2 = Double.parseDouble(args[5]);
                double z2 = Double.parseDouble(args[6]);

                feature.saveRoomCorner("room-pos1",
                        new Location(player.getWorld(), x1, y1, z1));
                feature.saveRoomCorner("room-pos2",
                        new Location(player.getWorld(), x2, y2, z2));

                sender.sendMessage("§aボス部屋の範囲を座標で登録しました。");
                return;
            } catch (NumberFormatException e) {
                sender.sendMessage("§c座標は数字で指定してください。");
                return;
            }
        }

        sender.sendMessage("§c使い方: /syovu setroom <pos1|pos2> または /syovu setroom <x1> <y1> <z1> <x2> <y2> <z2>");
    }

    private void handleSetArea(CommandSender sender, String[] args) {

        if (!sender.isOp() || !(sender instanceof Player player)) {
            sender.sendMessage("§cOPのプレイヤー専用です。");
            return;
        }

        if (args.length == 2
                && (args[1].equalsIgnoreCase("pos1") || args[1].equalsIgnoreCase("pos2"))) {
            feature.savePrefloorCorner("prefloor-" + args[1].toLowerCase(), player.getLocation());
            sender.sendMessage("§a前層エリアの角「" + args[1].toLowerCase() + "」を今の場所に登録しました。");
            return;
        }

        sender.sendMessage("§c使い方: /syovu setarea <pos1|pos2>");
    }

    private boolean isBoss(CommandSender sender) {
        return sender instanceof Player p && p.getUniqueId().equals(bossId);
    }

    /**
     * ボスプレイヤーをオンラインから探す（名前の大文字小文字は区別しない）
     */
    private Player findBossPlayer() {
        String name = feature.ownerName();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getName().equalsIgnoreCase(name)) {
                return p;
            }
        }
        return null;
    }

    private void broadcastToSession(String message) {
        for (UUID memberId : challengers) {
            Player member = Bukkit.getPlayer(memberId);
            if (member != null) {
                member.sendMessage(message);
            }
        }
        Player boss = bossId != null ? Bukkit.getPlayer(bossId) : null;
        if (boss != null) {
            boss.sendMessage(message);
        }
    }

    // =========================
    // 毎秒の進行
    // =========================

    private void resetRun() {
        elapsed = 0;
        gearGranted = 0;
        maceGranted = false;
        stock.clear();
        swapped = false;
        spawnToken++;
        registering = false;
        stage = 1;
        stageActive = false;
        stagesDone = false;
    }

    private void tick() {

        long now = System.currentTimeMillis();

        if (state == State.WAITING_ACCEPT && now > waitDeadline) {
            broadcastToSession("§7挑戦状は期限切れになりました。");
            resetSession();
            return;
        }

        if (state == State.FINISHED && now > rematchDeadline) {
            endSessionFully();
            return;
        }

        if (state != State.PREFLOOR) {
            return;
        }

        Player boss = Bukkit.getPlayer(bossId);

        if (boss == null) {
            return; // ボスの切断はQuitイベント側で処理
        }

        // --- ボスのアイテム蓄積 ---
        elapsed++;

        List<ItemStack> gear = BossLoadout.gearSequence(difficulty);
        int interval = BossLoadout.gearIntervalSeconds(difficulty);

        if (gearGranted < gear.size() && elapsed >= interval * (gearGranted + 1)) {
            stock.add(gear.get(gearGranted));
            gearGranted++;
            boss.sendMessage("§7（蓄積）装備がたまりました： " + gearGranted + "/" + gear.size());
        }

        if (difficulty == 4 && !maceGranted && elapsed >= 60) {
            stock.add(BossLoadout.mace());
            stock.add(BossLoadout.windCharges());
            maceGranted = true;
            boss.sendMessage("§7（蓄積）メイスとウィンドチャージがたまりました。");
        }

        boolean totemTime = (difficulty == 3 && elapsed % 30 == 0)
                || (difficulty == 4 && elapsed > 60 && (elapsed - 60) % 30 == 0);

        if (totemTime) {
            stock.add(BossLoadout.totem());
        }

        // --- 前層（ステージ）の生存確認：ワールドから対象モブが消えたらクリア ---
        if (!stagesDone) {
            if (registering) {
                return;
            }

            aliveMobs.removeIf(uuid -> {
                Entity e = Bukkit.getEntity(uuid);
                return e == null || e.isDead();
            });

            if (aliveMobs.isEmpty()) {

                if (stage < difficulty) {
                    int cleared = stage;
                    stage++;
                    if (boss != null) {
                        boss.sendMessage("§7挑戦者がステージ" + cleared + "を突破しました（経過 " + elapsed + "秒）。");
                    }
                    for (UUID memberId : aliveChallengers) {
                        Player member = Bukkit.getPlayer(memberId);
                        if (member != null) {
                            member.sendMessage("§aステージ" + cleared + " クリア！開始地点に戻される…");
                            member.teleport(feature.locationOf("start"));
                        }
                    }
                    spawnStage();
                } else {
                    stagesDone = true;
                    if (boss != null) {
                        boss.sendMessage("§e§l挑戦者が全ステージを突破しました（経過 " + elapsed + "秒）。まもなくボス部屋に到達します。");
                    }
                    for (UUID memberId : aliveChallengers) {
                        Player member = Bukkit.getPlayer(memberId);
                        if (member != null) {
                            member.sendMessage("§a§l全ステージクリア！ボス部屋に入れるようになった。");
                        }
                    }
                }
            }
            return;
        } else {
            // --- ボス部屋への突入判定（座標範囲） ---
            for (UUID memberId : aliveChallengers) {
                Player member = Bukkit.getPlayer(memberId);
                if (member != null && feature.bossRoomContains(member.getLocation())) {
                    swapBossInventory(boss);
                    break;
                }
            }
        }
    }

    /**
     * ステージごとのベースタイプ（1ゾンビ／2スケルトン／3くも／4エンダーマン）
     */
    private org.bukkit.entity.EntityType stageEntityType() {
        return switch (stage) {
            case 1 -> org.bukkit.entity.EntityType.ZOMBIE;
            case 2 -> org.bukkit.entity.EntityType.SKELETON;
            case 3 -> org.bukkit.entity.EntityType.SPIDER;
            default -> org.bukkit.entity.EntityType.ENDERMAN;
        };
    }

    private void spawnStage() {

        String mobId = feature.stageMob(stage);
        int count = feature.stageCount();
        Location center = feature.prefloorCenter();

        if (center == null) {
            return;
        }

        // 召喚前の同タイプ一覧（あとで差分を取るため、ワールド全体が対象）
        Set<UUID> beforeIds = new HashSet<>();
        for (LivingEntity e : center.getWorld().getLivingEntities()) {
            if (e.getType() == stageEntityType()) {
                beforeIds.add(e.getUniqueId());
            }
        }

        // 指定範囲内にランダムで湧かせる
        java.util.Random random = new java.util.Random();
        for (int n = 0; n < count; n++) {
            Location spot = feature.randomPrefloorLocation(random);
            if (spot == null) {
                spot = center;
            }
            spot.getChunk().load();
            // 床に埋まらないよう、足元が固体なら空気のある高さまで持ち上げる
            int lift = 0;
            while (lift < 4 && spot.getBlock().getType().isSolid()) {
                spot.add(0, 1, 0);
                lift++;
            }
            String loc = spot.getWorld().getName() + ","
                    + spot.getBlockX() + "," + spot.getBlockY() + "," + spot.getBlockZ();
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    "mm mobs spawn " + mobId + " 1 " + loc);
        }

        // 登録は少し遅らせて行う（MythicMobs の出現反映が次ティックになるため）
        int token = ++spawnToken;
        registering = true;
        org.bukkit.World world = center.getWorld();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (token != spawnToken || state != State.PREFLOOR) {
                return;
            }
            registering = false;

            aliveMobs.clear();
            for (LivingEntity e : world.getLivingEntities()) {
                if (e.getType() == stageEntityType() && !beforeIds.contains(e.getUniqueId())
                        && !(e instanceof Player)) {
                    aliveMobs.add(e.getUniqueId());
                }
            }

            plugin.getLogger().info("[OwnerBoss v4] stage=" + stage + " mob=" + mobId
                    + " requested=" + count + " registered=" + aliveMobs.size());

            stageActive = !aliveMobs.isEmpty();

            if (!stageActive) {
                plugin.getLogger().warning("オーナーボス：ステージ" + stage
                        + "の敵を召喚できませんでした（モブID: " + mobId + "）");
                broadcastToSession("§c敵の召喚に失敗しました（モブID: " + mobId
                        + "、登録 0/" + count + "、v4）。コンソールのログを確認してください。");
                endSessionFully();
                return;
            }

            for (UUID memberId : aliveChallengers) {
                Player member = Bukkit.getPlayer(memberId);
                if (member != null) {
                    member.sendMessage("§eステージ" + stage + "：敵が " + count + " 体現れた！全て倒せ！");
                }
            }
        }, 10L);
    }


    // =========================
    // ボスの所持品入れ替え・復元
    // =========================

    private void swapBossInventory(Player boss) {

        // この瞬間の場所を「戻り先」として記録し、ボス部屋へ転送
        bossReturn = boss.getLocation().clone();
        boss.teleport(feature.locationOf("boss"));

        // 元の所持品をファイルに退避（クラッシュしても復元できるように）
        saveBackup(boss);

        PlayerInventory inv = boss.getInventory();
        inv.clear();
        inv.setArmorContents(new ItemStack[4]);
        inv.setItemInOffHand(new ItemStack(org.bukkit.Material.AIR));

        inv.addItem(BossLoadout.carrots());
        for (ItemStack item : stock) {
            inv.addItem(item.clone());
        }

        swapped = true;
        state = State.BOSS_PREP;

        boss.sendMessage("§6§l挑戦者がボス部屋に到達！§r§e 所持品がボス用アイテムに入れ替わりました。");
        boss.sendMessage("§e装備を整えたら、準備完了を押してください。");
        boss.sendMessage(
                Component.text("[準備完了]", NamedTextColor.GREEN)
                        .clickEvent(ClickEvent.runCommand("/syovu ready"))
        );

        for (UUID memberId : aliveChallengers) {
            Player member = Bukkit.getPlayer(memberId);
            if (member != null) {
                member.sendMessage("§eボスが最終準備に入った…！");
            }
        }
    }

    private File backupFile() {
        return new File(plugin.getDataFolder(), "ownerboss-backup.yml");
    }

    private void saveBackup(Player boss) {

        YamlConfiguration backup = YamlConfiguration.loadConfiguration(backupFile());
        String base = boss.getUniqueId().toString();
        PlayerInventory inv = boss.getInventory();

        backup.set(base + ".location", bossReturn);

        for (int i = 0; i < inv.getContents().length; i++) {
            ItemStack item = inv.getContents()[i];
            if (item != null) {
                backup.set(base + ".contents." + i, item);
            }
        }
        for (int i = 0; i < inv.getArmorContents().length; i++) {
            ItemStack item = inv.getArmorContents()[i];
            if (item != null) {
                backup.set(base + ".armor." + i, item);
            }
        }
        if (inv.getItemInOffHand() != null) {
            backup.set(base + ".offhand", inv.getItemInOffHand());
        }

        try {
            backup.save(backupFile());
        } catch (IOException e) {
            plugin.getLogger().warning("オーナーボスの所持品退避に失敗: " + e.getMessage());
        }
    }

    /**
     * 退避した所持品を復元する（バックアップがあれば true）
     */
    private boolean restoreBackup(Player player) {

        File file = backupFile();

        if (!file.exists()) {
            return false;
        }

        YamlConfiguration backup = YamlConfiguration.loadConfiguration(file);
        String base = player.getUniqueId().toString();

        if (!backup.contains(base)) {
            return false;
        }

        PlayerInventory inv = player.getInventory();
        inv.clear();
        inv.setArmorContents(new ItemStack[4]);

        if (backup.isConfigurationSection(base + ".contents")) {
            for (String key : backup.getConfigurationSection(base + ".contents").getKeys(false)) {
                ItemStack item = backup.getItemStack(base + ".contents." + key);
                if (item != null) {
                    inv.setItem(Integer.parseInt(key), item);
                }
            }
        }
        if (backup.isConfigurationSection(base + ".armor")) {
            ItemStack[] armor = new ItemStack[4];
            for (String key : backup.getConfigurationSection(base + ".armor").getKeys(false)) {
                armor[Integer.parseInt(key)] = backup.getItemStack(base + ".armor." + key);
            }
            inv.setArmorContents(armor);
        }
        ItemStack offhand = backup.getItemStack(base + ".offhand");
        if (offhand != null) {
            inv.setItemInOffHand(offhand);
        }

        backup.set(base, null);

        try {
            backup.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("オーナーボスの所持品復元に失敗: " + e.getMessage());
        }

        return true;
    }

    // =========================
    // 終了処理
    // =========================

    private void finishBattle(boolean challengerWon) {

        Player boss = Bukkit.getPlayer(bossId);

        if (challengerWon) {
            for (UUID memberId : challengers) {
                Player member = Bukkit.getPlayer(memberId);
                if (member != null) {
                    if (aliveChallengers.contains(memberId)) {
                        member.sendTitle("§6§lVICTORY", "§eSyoveの残骸 Lv" + difficulty + " がドロップした！", 10, 60, 10);
                    } else {
                        member.sendMessage("§6仲間がボスを倒した！Syoveの残骸 Lv" + difficulty + " がドロップした。");
                    }
                }
            }
            if (boss != null) {
                boss.sendMessage("§c敗北…。Syoveの残骸を落としてしまった。");
            }
        } else {
            broadcastToSession("§7挑戦者は全滅した。");
            if (boss != null) {
                boss.sendMessage("§6§l防衛成功！");
            }
        }

        // ボスの所持品は結果が出た時点で復元する
        if (swapped && boss != null) {
            restoreBackup(boss);
        }
        swapped = false;

        state = State.FINISHED;
        bossRematch = null;
        challengerRematch = null;
        rematchDeadline = System.currentTimeMillis() + 60_000;

        Component prompt = Component.text("再戦しますか？ ", NamedTextColor.YELLOW)
                .append(Component.text("[続ける] ", NamedTextColor.GREEN)
                        .clickEvent(ClickEvent.runCommand("/syovu continue")))
                .append(Component.text("[やめる]", NamedTextColor.RED)
                        .clickEvent(ClickEvent.runCommand("/syovu decline")));

        if (boss != null) {
            boss.sendMessage(prompt);
        }
        for (UUID memberId : aliveChallengers) {
            Player member = Bukkit.getPlayer(memberId);
            if (member != null) {
                member.sendMessage(prompt);
            }
        }
    }

    private void startRematch() {

        Player boss = Bukkit.getPlayer(bossId);

        if (boss == null) {
            endSessionFully();
            return;
        }

        // 参加者はオンラインの元メンバー全員で再構成
        challengers.removeIf(memberId -> Bukkit.getPlayer(memberId) == null);
        aliveChallengers.clear();
        aliveChallengers.addAll(challengers);
        partyMode = challengers.size() > 1;

        for (UUID memberId : challengers) {
            Player member = Bukkit.getPlayer(memberId);
            member.teleport(feature.locationOf("start"));
            member.sendMessage("§a再戦開始！前層を突破してください。");
        }

        boss.teleport(feature.locationOf("boss"));
        boss.sendMessage("§a再戦開始。アイテムの蓄積がリセットされました。");

        resetRun();
        state = State.PREFLOOR;
        spawnStage();
    }

    private void endSessionFully() {

        Player boss = bossId != null ? Bukkit.getPlayer(bossId) : null;

        if (swapped && boss != null) {
            restoreBackup(boss);
        }

        for (UUID memberId : challengers) {
            Player member = Bukkit.getPlayer(memberId);
            Location back = returns.get(memberId);
            if (member != null && back != null) {
                member.teleport(back);
            }
        }
        if (boss != null && bossReturn != null) {
            boss.teleport(bossReturn);
        }

        resetSession();
    }

    private void resetSession() {
        state = State.IDLE;
        challengers.clear();
        aliveChallengers.clear();
        bossId = null;
        returns.clear();
        stock.clear();
        swapped = false;
        stagesDone = false;
        bossRematch = null;
        challengerRematch = null;
        sessionLeaderId = null;
    }

    // =========================
    // イベント
    // =========================

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {

        if (state == State.IDLE || state == State.WAITING_ACCEPT) {
            return;
        }

        Player dead = event.getEntity();
        UUID deadId = dead.getUniqueId();

        boolean isBoss = deadId.equals(bossId);
        boolean isChallenger = challengers.contains(deadId);

        if (!isBoss && !isChallenger) {
            return;
        }

        if (isBoss) {

            // ボスのアイテムは落とさない
            event.setKeepInventory(true);
            event.getDrops().clear();

            if (state == State.BATTLE) {
                // Syoveの残骸ドロップ
                dead.getWorld().dropItemNaturally(
                        dead.getLocation(), remnant.create(difficulty)
                );
                finishBattle(true);
            } else if (state == State.BOSS_PREP) {
                // 準備中に死んでもボス用アイテムは落とさない（リスポーンで継続）
                event.setKeepInventory(true);
                event.getDrops().clear();
            }
            // PREFLOOR / FINISHED のボスの死はセッションに影響しない
            return;
        }

        // 挑戦者の死亡
        if (partyMode) {
            // パーティ戦：アイテムロスト（通常ドロップ）
            aliveChallengers.remove(deadId);
            dead.sendMessage("§c倒れた…。アイテムをロストした。");
            broadcastToSession("§7" + dead.getName() + " が倒れた（残り " + aliveChallengers.size() + " 人）。");

            if (aliveChallengers.isEmpty()
                    && (state == State.BATTLE || state == State.PREFLOOR || state == State.BOSS_PREP)) {
                finishBattle(false);
            }
        } else {
            // ソロ：アイテムロストなし、その場で敗北
            event.setKeepInventory(true);
            event.getDrops().clear();
            if (state == State.BATTLE || state == State.PREFLOOR || state == State.BOSS_PREP) {
                finishBattle(false);
            }
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {

        Player player = event.getPlayer();
        UUID id = player.getUniqueId();

        if (id.equals(bossId) && (state == State.BOSS_PREP || state == State.BATTLE || state == State.FINISHED)) {
            event.setRespawnLocation(feature.locationOf("boss"));
            return;
        }

        if (challengers.contains(id)) {
            if (state == State.FINISHED || (partyMode && !aliveChallengers.contains(id))) {
                // 終了後 or パーティ戦で脱落した人は元の場所へ
                Location back = returns.get(id);
                if (back != null) {
                    event.setRespawnLocation(back);
                }
            } else if (state != State.IDLE) {
                event.setRespawnLocation(feature.locationOf("start"));
            }
        }
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent event) {

        if (state == State.IDLE) {
            return;
        }

        if (!(event.getEntity() instanceof Player victim)
                || !(event.getDamager() instanceof Player damager)) {
            return;
        }

        boolean victimIsChallenger = challengers.contains(victim.getUniqueId());
        boolean damagerIsChallenger = challengers.contains(damager.getUniqueId());
        boolean victimIsBoss = victim.getUniqueId().equals(bossId);
        boolean damagerIsBoss = damager.getUniqueId().equals(bossId);

        // 挑戦者同士のフレンドリーファイアは常に無効
        if (victimIsChallenger && damagerIsChallenger) {
            event.setCancelled(true);
            return;
        }

        // ボス戦以外でボス⇔挑戦者の攻撃は無効
        if (state != State.BATTLE
                && ((victimIsBoss && damagerIsChallenger)
                || (victimIsChallenger && damagerIsBoss))) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {

        if (state == State.IDLE) {
            return;
        }

        UUID id = event.getPlayer().getUniqueId();

        if (id.equals(bossId)) {
            // ボスが落ちた場合、所持品はバックアップから次回ログイン時に自動復元される
            swapped = false;
            for (UUID memberId : challengers) {
                Player member = Bukkit.getPlayer(memberId);
                Location back = returns.get(memberId);
                if (member != null) {
                    member.sendMessage("§cボスが切断したため、挑戦は中止されました。");
                    if (back != null) {
                        member.teleport(back);
                    }
                }
            }
            resetSession();
            return;
        }

        if (challengers.contains(id)) {
            aliveChallengers.remove(id);
            broadcastToSession("§7" + event.getPlayer().getName() + " が切断しました。");

            if (aliveChallengers.isEmpty()
                    && (state == State.PREFLOOR || state == State.BOSS_PREP || state == State.BATTLE)) {
                finishBattle(false);
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {

        // クラッシュ等で復元できなかった所持品があれば自動で戻す
        if (state == State.IDLE) {
            if (restoreBackup(event.getPlayer())) {
                event.getPlayer().sendMessage("§aオーナーボスダンジョンの退避アイテムを復元しました。");
            }
        }
    }
}
