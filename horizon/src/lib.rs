//! Crimson Tide for Horizon: players who group up risk a night of more, stronger and rarer mobs.
mod menu;
mod rules;
mod settings;
mod table;
mod tide;

use std::sync::Mutex;

use mod_api::{
    self, CanPlayerSleepEvent, Command, CommandArgumentValue, ConfigPath, Flow, Hooks, Host,
    HostSide, LevelRandomHost, LevelTickPostEvent, LivingDamagePostEvent, LivingDeathEvent,
    RegisterCommandsEvent, RunModCommandEvent, ServerAboutToStartEvent, ServerHost, Text,
};

use settings::{CATEGORIES, Settings};
use tide::Tides;

const OVERWORLD: &str = "minecraft:overworld";
const FILE: &str = "crimson_tide.properties";

#[derive(Default)]
struct State {
    /// Read from the file on first use.
    settings: Option<Settings>,
    tides: Tides,
    /// Hits seen where commands can't run, as (victim, attacker) entity ids.
    hits: Vec<(i32, i32)>,
}

#[derive(Default)]
struct CrimsonTide {
    state: Mutex<State>,
}

fn save(host: &dyn Host, settings: &Settings) -> bool {
    ConfigPath::new(FILE)
        .and_then(|path| host.config_files().write(&path, settings.write().as_bytes()))
        .is_ok()
}

fn load(host: &dyn Host) -> Settings {
    let mut settings = Settings::default();
    let file = ConfigPath::new(FILE).and_then(|path| host.config_files().read(&path));
    match file {
        Ok(bytes) => settings.read(&String::from_utf8_lossy(&bytes)),
        // No file yet: leave one for the admin to edit.
        Err(_) => {
            save(host, &settings);
        }
    }
    settings
}

#[mod_api::horizon_mod]
impl Hooks for CrimsonTide {
    fn server_about_to_start(&self, _: &mut dyn ServerHost, _: &mut ServerAboutToStartEvent) {
        *self.state.lock().unwrap() = State::default();
    }

    fn level_tick_post(&self, host: HostSide<'_>, event: &mut LevelTickPostEvent) {
        let HostSide::Server(host) = host else { return };
        if event.level.dimension_id() != OVERWORLD {
            return;
        }
        let mut state = self.state.lock().unwrap();
        let State { settings, tides, hits } = &mut *state;
        let settings = settings.get_or_insert_with(|| load(host));
        for (victim, attacker) in hits.drain(..) {
            tide::on_hit(host, settings, event.level, victim, attacker);
        }
        tides.tick(host, settings, event.level);
    }

    fn living_damage_post(&self, _: &mut dyn LevelRandomHost, event: &mut LivingDamagePostEvent<'_>) {
        if event.kind == "minecraft:player" && event.source.causing != 0 {
            let mut state = self.state.lock().unwrap();
            // Bounded in case the overworld is not ticking.
            if state.hits.len() < 256 {
                state.hits.push((event.entity, event.source.causing));
            }
        }
    }

    fn living_death(&self, host: &mut dyn ServerHost, event: &mut LivingDeathEvent<'_>) -> Flow {
        if !event.cancelled {
            let mut state = self.state.lock().unwrap();
            if let Some(settings) = &state.settings {
                tide::on_death(host, settings, event.entity, event.source.causing);
            }
            state.hits.retain(|(_, attacker)| *attacker != event.entity as i32);
        }
        Flow::Continue
    }

    fn can_player_sleep(&self, host: &mut dyn ServerHost, event: &mut CanPlayerSleepEvent<'_>) {
        if event.problem.is_some() {
            return;
        }
        let state = self.state.lock().unwrap();
        let Some(settings) = &state.settings else { return };
        let Some(player) = host.player(event.player) else { return };
        let overworld = player.level(host).is_some_and(|l| l.dimension_id() == OVERWORLD);
        if overworld && settings.flag("block_sleep") && state.tides.covers(host, player) {
            *event.problem = Some("other_problem".into());
            let _ = player.action_bar(host, Text::literal(settings.text("sleep_message")));
        }
    }

    fn register_commands(&self, _: &mut dyn ServerHost, event: &mut RegisterCommandsEvent<'_>) {
        event.commands.push(Command::new("crimsontide status"));
        for usage in [
            "crimsontide start",
            "crimsontide stop",
            "crimsontide config",
            "crimsontide config reset",
            "crimsontide config open <category:word>",
            "crimsontide config set <key:word> <value:text>",
            "crimsontide config apply <category:word> <values:text>",
        ] {
            event.commands.push(Command::op(usage, 2));
        }
    }

    fn run_mod_command(&self, host: &mut dyn ServerHost, event: &mut RunModCommandEvent<'_>) -> Flow {
        let words: Vec<&str> = event.command.literals.iter().map(String::as_str).collect();
        if words.first() != Some(&"crimsontide") {
            return Flow::Continue;
        }
        let argument = |name: &str| match event.command.argument(name) {
            Some(CommandArgumentValue::String(value)) => value.clone(),
            _ => String::new(),
        };
        let mut state = self.state.lock().unwrap();
        let State { settings, tides, .. } = &mut *state;
        let settings = settings.get_or_insert_with(|| load(host));
        let player = event.command.player();
        // Ok(Some) is a line for the sender; Ok(None) stays quiet.
        let outcome: Result<Option<String>, String> = match words[1..] {
            ["status"] => Ok(Some(format!("Active Crimson Tides: {}", tides.count()))),
            ["start"] => tides.force(host, settings, player).map(|()| None),
            ["stop"] => Ok(Some(format!("Stopped {} tide(s)", tides.stop_all(host, settings)))),
            ["config"] => show(host, player, &menu::main(tides.count() > 0)),
            ["config", "open"] => {
                let category = argument("category");
                if CATEGORIES.contains(&category.as_str()) {
                    show(host, player, &menu::category(settings, &category))
                } else {
                    Err("Unknown category".into())
                }
            }
            ["config", rest] => {
                let mut changed = settings.clone();
                let result = match rest {
                    "set" => changed.set(&argument("key"), &argument("value")),
                    "apply" => changed.apply(&argument("category"), &argument("values")),
                    "reset" => {
                        changed = Settings::default();
                        Ok(())
                    }
                    _ => Err("Unknown command".into()),
                };
                result.and_then(|()| {
                    if !save(host, &changed) {
                        return Err("Could not save the settings file".into());
                    }
                    *settings = changed;
                    if rest == "apply" {
                        show(host, player, &menu::main(tides.count() > 0))?;
                    }
                    Ok(Some("Crimson Tide settings saved".into()))
                })
            }
            _ => Err("Unknown command".into()),
        };
        match outcome {
            Ok(Some(line)) => {
                let _ = host.commands().feedback(Text::literal(&line));
            }
            Ok(None) => {}
            Err(line) => {
                let _ = host.commands().failure(Text::literal(&line));
            }
        }
        Flow::Cancel
    }
}

fn show(
    host: &mut dyn ServerHost,
    player: Option<mod_api::PlayerRef>,
    dialog: &str,
) -> Result<Option<String>, String> {
    let player = player.ok_or("Only a player can open the menu")?;
    let result = host.commands().run_command_with_output(&format!("dialog show {} {dialog}", tide::uuid(player.uuid())));
    if result.success {
        Ok(None)
    } else {
        Err(result.feedback.join(" "))
    }
}
