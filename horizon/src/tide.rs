//! Tides in the world. Mob state lives in entity tags.
use std::collections::{HashMap, HashSet};

use mod_api::{
    AttributeModifier, AttributeOperation, BossBarColor, EntityRef, Heightmap, Identifier, LevelRef,
    LightLayer, ModifierLifetime, PlayerRef, ServerHost, Text,
};

use crate::OVERWORLD;
use crate::rules::{self, Rarity, Tier};
use crate::settings::Settings;

const BUFFED: &str = "crimson_tide.buffed";
const EXTRA: &str = "crimson_tide.extra";
const FORCED_DURATION: i64 = 10_000;
const ATTRIBUTES: [&str; 2] = ["max_health", "attack_damage"];

/// A UUID as commands take it.
pub fn uuid(id: u128) -> String {
    let h = format!("{id:032x}");
    format!("{}-{}-{}-{}-{}", &h[..8], &h[8..12], &h[12..16], &h[16..20], &h[20..])
}

fn tag(rarity: Rarity) -> String {
    format!("crimson_tide.{}", rarity.key())
}

fn rarity_of(tags: &[String]) -> Option<Rarity> {
    Rarity::ALL.into_iter().find(|r| tags.contains(&tag(*r)))
}

fn command_on(host: &mut dyn ServerHost, entity: EntityRef, line: impl Fn(&str) -> String) {
    if let Some(id) = entity.uuid(host) {
        host.commands().run_command(&line(&uuid(id)));
    }
}

fn position(host: &dyn ServerHost, player: PlayerRef) -> Option<[f64; 3]> {
    player.entity().position(host)
}

fn scale(host: &mut dyn ServerHost, entity: EntityRef, name: &str, bonus: f64) {
    let Some(living) = host.living(entity) else { return };
    let Ok(id) = Identifier::parse(&format!("crimson_tide:{name}")) else { return };
    if bonus > 0.0 {
        for attribute in ATTRIBUTES {
            // A mob without the attribute refuses it.
            living.replace_attribute_modifier(host, attribute, AttributeModifier::new(id.clone(), bonus, AttributeOperation::AddMultipliedTotal), ModifierLifetime::Transient);
        }
    }
}

fn buff(host: &mut dyn ServerHost, settings: &Settings, mob: EntityRef, bonus: f64, rarity: Option<Rarity>) {
    mob.add_tag(host, BUFFED);
    scale(host, mob, "tier", bonus);
    if let Some(rarity) = rarity {
        let key = rarity.key();
        mob.add_tag(host, &tag(rarity));
        scale(host, mob, "rarity", settings.decimal(&format!("{key}_strength_bonus")));
        for (effect, _) in settings.effects(&format!("{key}_effects")) {
            command_on(host, mob, |who| format!("effect give {who} minecraft:{effect} infinite 0"));
        }
        let color = match rarity {
            Rarity::Elite => "yellow",
            Rarity::Champion => "light_purple",
            Rarity::Nightlord => "dark_red",
        };
        let kind = mob
            .kind(host)
            .map(|kind| kind.id(host).to_string())
            .unwrap_or_default();
        let kind = kind.rsplit(':').next().unwrap_or("").replace('_', " ");
        let mut name = Text::literal(&format!("{} {kind}", settings.text(&format!("{key}_name"))));
        name.style.color = Some(color.into());
        let _ = mob.set_custom_name(host, Some(name));
        mob.set_custom_name_visible(host, true);
    }
    if let Some(living) = host.living(mob) {
        if let Some(max) = living.max_health(host) {
            living.set_health(host, max);
        }
    }
}

/// Undoes `buff` on a mob that outlived its tide.
fn strip(host: &mut dyn ServerHost, settings: &Settings, mob: EntityRef, tags: &[String]) {
    if tags.iter().any(|t| t == EXTRA) {
        mob.discard(host);
        return;
    }
    if let Some(living) = host.living(mob) {
        for name in ["tier", "rarity"] {
            if let Ok(id) = Identifier::parse(&format!("crimson_tide:{name}")) {
                for attribute in ATTRIBUTES {
                    living.remove_attribute_modifier(host, attribute, &id);
                }
            }
        }
    }
    if let Some(rarity) = rarity_of(tags) {
        for (effect, _) in settings.effects(&format!("{}_effects", rarity.key())) {
            command_on(host, mob, |who| format!("effect clear {who} minecraft:{effect}"));
        }
        let _ = mob.set_custom_name(host, None);
        mob.set_custom_name_visible(host, false);
        mob.remove_tag(host, &tag(rarity));
    }
    mob.remove_tag(host, BUFFED);
}

pub fn on_hit(host: &mut dyn ServerHost, settings: &Settings, level: LevelRef, victim: i32, attacker: i32) {
    let (Some(victim), Some(attacker)) = (host.entity(victim as u32), host.entity(attacker as u32)) else {
        return;
    };
    let Some(rarity) = attacker.tags(host).and_then(|tags| rarity_of(&tags)) else { return };
    let players = level.online_players(host).unwrap_or_default();
    if !players.iter().any(|p| p.entity() == victim) {
        return;
    }
    for (effect, seconds) in settings.effects(&format!("{}_hit_effects", rarity.key())) {
        let seconds = if seconds == 0 { 5 } else { seconds };
        command_on(host, victim, |who| format!("effect give {who} minecraft:{effect} {seconds} 0"));
    }
}

pub fn on_death(host: &mut dyn ServerHost, settings: &Settings, mob: u32, killer: i32) {
    let Some(mob) = host.entity(mob) else { return };
    let Some(rarity) = mob.tags(host).and_then(|tags| rarity_of(&tags)) else { return };
    let killed_by_player = host.entity(killer as u32).is_some_and(|killer| {
        host.level(OVERWORLD)
            .and_then(|level| level.online_players(host))
            .is_some_and(|players| players.iter().any(|p| p.entity() == killer))
    });
    let Some([x, y, z]) = mob.position(host) else { return };
    if !killed_by_player {
        return;
    }
    let key = rarity.key();
    for loot in settings.loot(&format!("{key}_loot")) {
        if fastrand::f64() < loot.chance {
            let count = fastrand::u32(loot.min..=loot.max);
            host.commands().run_command(&format!(
                "summon item {x} {y} {z} {{Item:{{id:\"minecraft:{}\",count:{count}}}}}",
                loot.id
            ));
        }
    }
    let xp = settings.integer(&format!("{key}_xp"));
    if xp > 0 {
        host.commands().run_command(&format!("summon experience_orb {x} {y} {z} {{Value:{xp}s}}"));
    }
}

struct Tide {
    x: f64,
    z: f64,
    radius: f64,
    /// Game time at which a command-started tide ends; None ends at dawn.
    ends_at: Option<i64>,
    mobs: HashSet<u128>,
    nightlord: Option<u128>,
    nightlords: i64,
    number: u32,
}

impl Tide {
    fn covers_point(&self, pos: [f64; 3]) -> bool {
        (pos[0] - self.x).hypot(pos[2] - self.z) <= self.radius
    }

    fn players(&self, host: &dyn ServerHost, level: LevelRef) -> Vec<(PlayerRef, [f64; 3])> {
        level
            .online_players(host)
            .unwrap_or_default()
            .into_iter()
            .filter(|p| p.is_spectator(host) != Some(true))
            .filter(|p| p.entity().is_alive(host) != Some(false))
            .filter_map(|p| Some((p, position(host, p)?)))
            .filter(|(_, pos)| self.covers_point(*pos))
            .collect()
    }

    fn bar_id(&self, name: &str) -> String {
        format!("crimson_tide:{name}_{}", self.number)
    }

    /// Shows a bar to exactly `players`, at `filled` of 1000.
    fn bar(&self, host: &mut dyn ServerHost, name: &str, text: &str, color: BossBarColor, filled: f64, players: &[(PlayerRef, [f64; 3])]) {
        let id = self.bar_id(name);
        let bar = match host.boss_bar(&id) {
            Some(bar) => bar,
            None => {
                let Ok(Some(bar)) = host.create_boss_bar(&id, Text::literal(text)) else { return };
                bar.set_color(host, color);
                bar.set_max(host, 1000);
                bar
            }
        };
        bar.set_value(host, (filled.clamp(0.0, 1.0) * 1000.0) as i32);
        for old in bar.players(host).unwrap_or_default() {
            if !players.iter().any(|(p, _)| *p == old) {
                bar.remove_player(host, old);
            }
        }
        for (player, _) in players {
            bar.add_player(host, *player);
        }
    }

    fn remove_bar(&self, host: &mut dyn ServerHost, name: &str) {
        if let Some(bar) = host.boss_bar(&self.bar_id(name)) {
            bar.remove(host);
        }
    }

    fn update(&mut self, host: &mut dyn ServerHost, settings: &Settings, level: LevelRef, waves: bool) {
        let players = self.players(host, level);
        let start = settings.integer("night_start");
        let (left, length) = match self.ends_at {
            Some(end) => (end - level.game_time(host).unwrap_or(end), FORCED_DURATION),
            None => {
                let length = rules::since_start(settings.integer("night_end"), start).max(1);
                (length - rules::since_start(level.day_time(host).unwrap_or(0), start), length)
            }
        };
        self.bar(host, "tide", settings.text("event_name"), BossBarColor::Red, left as f64 / length as f64, &players);
        self.update_nightlord(host, settings, &players);
        if players.is_empty() || level.difficulty(host) == Some("peaceful") {
            return;
        }
        let tiers = settings.tiers();
        // Too few players left to reach a tier: fall back to the weakest one.
        let Some(tier) = rules::tier_for(&tiers, players.len())
            .or_else(|| tiers.iter().min_by_key(|t| t.players).copied())
        else {
            return;
        };
        self.buff_nearby(host, settings, level, &players, tier);
        if waves && level.game_rule(host, "minecraft:spawn_monsters").ok().flatten().map_or(true, |v| format!("{v:?}").contains("true")) {
            self.spawn(host, settings, level, &players, tier);
        }
    }

    fn update_nightlord(&self, host: &mut dyn ServerHost, settings: &Settings, players: &[(PlayerRef, [f64; 3])]) {
        let lord = self
            .nightlord
            .and_then(|id| host.entity_by_uuid(mod_api::EntityUuid(id)))
            .and_then(|e| host.living(e));
        let health = lord.and_then(|l| Some((l.health(host)?, l.max_health(host)?)));
        match health {
            Some((health, max)) if health > 0.0 => self.bar(
                host,
                "nightlord",
                settings.text("nightlord_name"),
                BossBarColor::Purple,
                f64::from(health / max),
                players,
            ),
            _ => self.remove_bar(host, "nightlord"),
        }
    }

    fn apply(&mut self, host: &mut dyn ServerHost, settings: &Settings, mob: EntityRef, tier: Tier) {
        let Some(id) = mob.uuid(host) else { return };
        // A player's name tag is never overwritten.
        let named = matches!(mob.custom_name(host), Ok(Some(_)));
        let rarity = if named {
            None
        } else {
            rules::rarity(
                fastrand::f64(),
                fastrand::f64(),
                tier.rare_chance,
                self.nightlords < settings.integer("nightlords_per_tide"),
                settings.decimal("nightlord_share"),
                settings.decimal("champion_share"),
            )
        };
        self.mobs.insert(id);
        buff(host, settings, mob, tier.strength_bonus, rarity);
        if rarity == Some(Rarity::Nightlord) {
            self.nightlords += 1;
            self.nightlord = Some(id);
        }
    }

    fn buff_nearby(&mut self, host: &mut dyn ServerHost, settings: &Settings, level: LevelRef, players: &[(PlayerRef, [f64; 3])], tier: Tier) {
        let wanted = settings.ids("mobs");
        for (_, [x, y, z]) in players {
            let found = level
                .entities_in(host, [x - 48.0, y - 24.0, z - 48.0], [x + 48.0, y + 24.0, z + 48.0])
                .unwrap_or_default();
            for mob in found {
                let kind = mob.kind(host).map(|k| k.id(host).to_string());
                let target = kind
                    .as_deref()
                    .and_then(|k| k.strip_prefix("minecraft:"))
                    .is_some_and(|k| wanted.contains(&k));
                if target && !mob.tags(host).is_some_and(|t| t.iter().any(|t| t == BUFFED)) {
                    self.apply(host, settings, mob, tier);
                }
            }
        }
    }

    fn spawn(&mut self, host: &mut dyn ServerHost, settings: &Settings, level: LevelRef, players: &[(PlayerRef, [f64; 3])], tier: Tier) {
        let types = settings.ids("mobs");
        if types.is_empty() {
            return;
        }
        let mut extras = self
            .mobs
            .iter()
            .filter(|id| {
                host.entity_by_uuid(mod_api::EntityUuid(**id))
                    .and_then(|e| e.tags(host))
                    .is_some_and(|tags| tags.iter().any(|t| t == EXTRA))
            })
            .count() as i64;
        let cap = settings.integer("max_mobs").min(settings.integer("mobs_per_player") * players.len() as i64);
        let near = settings.integer("min_distance") as f64;
        let far = (settings.integer("max_distance") as f64).max(near + 1.0);
        for (_, [px, _, pz]) in players {
            for _ in 0..tier.wave_mobs {
                if extras >= cap {
                    return;
                }
                for _attempt in 0..10 {
                    let angle = fastrand::f64() * std::f64::consts::TAU;
                    let distance = near + fastrand::f64() * (far - near);
                    let (x, z) = (
                        (px + angle.cos() * distance).floor() as i32,
                        (pz + angle.sin() * distance).floor() as i32,
                    );
                    let Some(y) = surface(host, level, x, z) else { continue };
                    let at = [f64::from(x) + 0.5, f64::from(y), f64::from(z) + 0.5];
                    let crowded = players
                        .iter()
                        .any(|(_, p)| (p[0] - at[0]).hypot(p[2] - at[2]) < near - 4.0);
                    // Block light keeps a lit base safe, as with vanilla spawning.
                    if crowded || level.brightness(host, LightLayer::Block, [x, y, z]) != Some(0) {
                        continue;
                    }
                    let kind = types[fastrand::usize(..types.len())];
                    let Some(id) = host.summon(OVERWORLD, &format!("minecraft:{kind}"), at, Default::default()) else {
                        break;
                    };
                    if let Some(mob) = host.entity(id) {
                        mob.add_tag(host, EXTRA);
                        self.apply(host, settings, mob, tier);
                        extras += 1;
                    }
                    break;
                }
            }
        }
    }

    fn end(&self, host: &mut dyn ServerHost, settings: &Settings, level: LevelRef) {
        for id in &self.mobs {
            if let Some(mob) = host.entity_by_uuid(mod_api::EntityUuid(*id)) {
                let tags = mob.tags(host).unwrap_or_default();
                strip(host, settings, mob, &tags);
            }
        }
        self.remove_bar(host, "tide");
        self.remove_bar(host, "nightlord");
        for (player, _) in self.players(host, level) {
            let _ = player.tell(host, Text::literal(settings.text("end_message")));
        }
    }
}

/// The first free height above ground in a loaded chunk.
fn surface(host: &dyn ServerHost, level: LevelRef, x: i32, z: i32) -> Option<i32> {
    let chunk = level.chunk_ref(host, [x >> 4, z >> 4])?;
    let heights = chunk.heightmap(host, Heightmap::MotionBlockingNoLeaves)?;
    heights
        .get(((z & 15) * 16 + (x & 15)) as usize)
        .map(|y| i32::from(*y))
}

/// All tides. Kept in memory: a restart ends them.
#[derive(Default)]
pub struct Tides {
    active: Vec<Tide>,
    last_tide_day: HashMap<u128, i64>,
    rolled_day: Option<i64>,
    ticks: u64,
    started: u32,
}

impl Tides {
    pub fn count(&self) -> usize {
        self.active.len()
    }

    pub fn covers(&self, host: &dyn ServerHost, player: PlayerRef) -> bool {
        position(host, player).is_some_and(|pos| self.active.iter().any(|t| t.covers_point(pos)))
    }

    pub fn tick(&mut self, host: &mut dyn ServerHost, settings: &Settings, level: LevelRef) {
        self.ticks += 1;
        if self.ticks % 20 != 0 {
            return;
        }
        let Some(time) = level.day_time(host) else { return };
        let now = level.game_time(host).unwrap_or(0);
        let start = settings.integer("night_start");
        let end = settings.integer("night_end");
        let mut kept = Vec::new();
        for tide in self.active.drain(..) {
            let over = match tide.ends_at {
                Some(at) => now >= at,
                None => !rules::is_night(time, start, end),
            };
            if over {
                tide.end(host, settings, level);
            } else {
                kept.push(tide);
            }
        }
        self.active = kept;
        // Roll once per night, at nightfall only.
        let day = time.div_euclid(24_000);
        if settings.flag("enabled")
            && rules::is_night(time, start, end)
            && rules::since_start(time, start) < 1000
            && self.rolled_day != Some(day)
        {
            self.rolled_day = Some(day);
            self.roll(host, settings, level, day);
        }
        let waves = (self.ticks / 20) % settings.integer("wave_seconds").max(1) as u64 == 0;
        for tide in &mut self.active {
            tide.update(host, settings, level, waves);
        }
        self.sweep(host, level);
    }

    /// Strips mobs left over from a finished tide (unloaded chunk or restart) near players.
    fn sweep(&self, host: &mut dyn ServerHost, level: LevelRef) {
        if !self.active.is_empty() {
            return;
        }
        let settings = Settings::default();
        for player in level.online_players(host).unwrap_or_default() {
            let Some([x, y, z]) = position(host, player) else { continue };
            let found = level
                .entities_in(host, [x - 48.0, y - 24.0, z - 48.0], [x + 48.0, y + 24.0, z + 48.0])
                .unwrap_or_default();
            for mob in found {
                let tags = mob.tags(host).unwrap_or_default();
                if tags.iter().any(|t| t == BUFFED) {
                    strip(host, &settings, mob, &tags);
                }
            }
        }
    }

    fn roll(&mut self, host: &mut dyn ServerHost, settings: &Settings, level: LevelRef, today: i64) {
        let players: Vec<(PlayerRef, [f64; 3])> = level
            .online_players(host)
            .unwrap_or_default()
            .into_iter()
            .filter(|p| p.is_spectator(host) != Some(true))
            .filter_map(|p| Some((p, position(host, p)?)))
            .collect();
        let points: Vec<(f64, f64)> = players.iter().map(|(_, p)| (p[0], p[2])).collect();
        for group in rules::groups(&points, settings.integer("group_radius") as f64) {
            let group: Vec<_> = group.into_iter().map(|i| players[i]).collect();
            let Some(tier) = rules::tier_for(&settings.tiers(), group.len()) else { continue };
            let blocked = group.iter().any(|(p, pos)| {
                self.active.iter().any(|t| t.covers_point(*pos))
                    || !rules::off_cooldown(
                        self.last_tide_day.get(&p.uuid()).copied(),
                        today,
                        settings.integer("cooldown_nights"),
                    )
            });
            if !blocked && fastrand::f64() < tier.chance {
                self.start(host, settings, level, &group, false);
            }
        }
    }

    fn start(&mut self, host: &mut dyn ServerHost, settings: &Settings, level: LevelRef, group: &[(PlayerRef, [f64; 3])], forced: bool) {
        let count = group.len().max(1) as f64;
        let x = group.iter().map(|(_, p)| p[0]).sum::<f64>() / count;
        let z = group.iter().map(|(_, p)| p[2]).sum::<f64>() / count;
        let spread = group.iter().map(|(_, p)| (p[0] - x).hypot(p[2] - z)).fold(0.0, f64::max);
        let day = level.day_time(host).unwrap_or(0).div_euclid(24_000);
        self.started += 1;
        for (player, pos) in group {
            self.last_tide_day.insert(player.uuid(), day);
            let mut title = Text::literal(settings.text("start_title"));
            title.style.color = Some("dark_red".into());
            let _ = player.title(host, title);
            level.play_sound(host, "minecraft:entity.wither.spawn", *pos, mod_api::SoundSource::Hostile, 0.6, 0.6);
        }
        self.active.push(Tide {
            x,
            z,
            radius: (settings.integer("group_radius") as f64).max(spread + 16.0),
            ends_at: forced.then(|| level.game_time(host).unwrap_or(0) + FORCED_DURATION),
            mobs: HashSet::new(),
            nightlord: None,
            nightlords: 0,
            number: self.started,
        });
    }

    pub fn force(&mut self, host: &mut dyn ServerHost, settings: &Settings, player: Option<PlayerRef>) -> Result<(), String> {
        const REFUSAL: &str = "Stand in the Overworld, outside an active Crimson Tide";
        let player = player.ok_or(REFUSAL)?;
        let level = host.level(OVERWORLD).ok_or(REFUSAL)?;
        let here = position(host, player).ok_or(REFUSAL)?;
        if player.level(host) != Some(level) || self.covers(host, player) {
            return Err(REFUSAL.into());
        }
        let radius = settings.integer("group_radius") as f64;
        let group: Vec<_> = level
            .online_players(host)
            .unwrap_or_default()
            .into_iter()
            .filter(|p| p.is_spectator(host) != Some(true))
            .filter_map(|p| Some((p, position(host, p)?)))
            .filter(|(_, p)| (p[0] - here[0]).hypot(p[2] - here[2]) <= radius)
            .collect();
        let group = if group.is_empty() { vec![(player, here)] } else { group };
        self.start(host, settings, level, &group, true);
        Ok(())
    }

    pub fn stop_all(&mut self, host: &mut dyn ServerHost, settings: &Settings) -> usize {
        let count = self.active.len();
        if let Some(level) = host.level(OVERWORLD) {
            for tide in self.active.drain(..) {
                tide.end(host, settings, level);
            }
        }
        count
    }
}
