//! `config/crimson_tide.properties`, the same file the Fabric version reads.
use std::collections::BTreeMap;

use crate::rules::Tier;
use crate::table::TABLE;

#[derive(Clone, Copy, PartialEq)]
pub enum Type {
    Int,
    Decimal,
    Bool,
    Text,
    Ids,
    Effects,
    Loot,
}

pub struct Setting {
    pub category: &'static str,
    pub key: &'static str,
    pub kind: Type,
    pub fallback: &'static str,
    pub min: f64,
    pub max: f64,
}

pub const fn s(
    category: &'static str,
    key: &'static str,
    kind: Type,
    fallback: &'static str,
    min: f64,
    max: f64,
) -> Setting {
    Setting { category, key, kind, fallback, min, max }
}

pub const CATEGORIES: [&str; 7] =
    ["general", "tiers", "spawning", "elite", "champion", "nightlord", "messages"];

pub struct Loot {
    pub id: String,
    pub min: u32,
    pub max: u32,
    pub chance: f64,
}

#[derive(Clone)]
pub struct Settings(BTreeMap<&'static str, String>);

impl Default for Settings {
    fn default() -> Self {
        Self(TABLE.iter().map(|s| (s.key, s.fallback.to_string())).collect())
    }
}

fn list(value: &str) -> impl Iterator<Item = &str> {
    value.split(',').map(str::trim).filter(|part| !part.is_empty())
}

fn is_id(id: &str) -> bool {
    !id.is_empty() && id.bytes().all(|c| c.is_ascii_lowercase() || c.is_ascii_digit() || c == b'_')
}

fn parse_loot(part: &str) -> Option<Loot> {
    let mut fields = part.split(':');
    let id = fields.next().filter(|id| is_id(id))?.to_string();
    let count = fields.next()?;
    let (min, max) = count.split_once('-').unwrap_or((count, count));
    let (min, max): (u32, u32) = (min.parse().ok()?, max.parse().ok()?);
    let chance: f64 = fields.next().map_or(Some(1.0), |c| c.parse().ok())?;
    (min >= 1 && max >= min && max <= 64 && (0.0..=1.0).contains(&chance))
        .then_some(Loot { id, min, max, chance })
}

fn check(setting: &Setting, value: &str) -> Result<(), String> {
    let ok = match setting.kind {
        Type::Int => value
            .parse::<i64>()
            .is_ok_and(|n| (setting.min..=setting.max).contains(&(n as f64))),
        Type::Decimal => value
            .parse::<f64>()
            .is_ok_and(|n| (setting.min..=setting.max).contains(&n)),
        Type::Bool => value == "true" || value == "false",
        // Quotes and backslashes would break out of the commands the text is put into.
        Type::Text => value.chars().count() <= 100 && !value.contains(['|', '\\', '"', '\n']),
        Type::Ids => list(value).all(is_id),
        Type::Effects => list(value).all(|part| match part.split_once(':') {
            Some((id, seconds)) => is_id(id) && seconds.parse::<u32>().is_ok(),
            None => is_id(part),
        }),
        Type::Loot => list(value).all(|part| parse_loot(part).is_some()),
    };
    if ok {
        return Ok(());
    }
    Err(match setting.kind {
        Type::Int | Type::Decimal => {
            format!("{} must be from {} to {}", setting.key, setting.min, setting.max)
        }
        _ => format!("{} has a bad value: {value}", setting.key),
    })
}

fn find(key: &str) -> Option<&'static Setting> {
    TABLE.iter().find(|s| s.key == key)
}

impl Settings {
    pub fn set(&mut self, key: &str, value: &str) -> Result<(), String> {
        let setting = find(key).ok_or_else(|| format!("Unknown setting {key}"))?;
        let value = value.trim();
        check(setting, value)?;
        self.0.insert(setting.key, value.to_string());
        Ok(())
    }

    /// Saves one category from the menu: values separated by `|`. All or nothing.
    pub fn apply(&mut self, category: &str, joined: &str) -> Result<(), String> {
        let entries: Vec<&Setting> = TABLE.iter().filter(|s| s.category == category).collect();
        let parts: Vec<&str> = joined.split('|').map(str::trim).collect();
        if entries.is_empty() || entries.len() != parts.len() {
            return Err(format!("Wrong number of values for {category}"));
        }
        for (setting, part) in entries.iter().zip(&parts) {
            check(setting, part)?;
        }
        for (setting, part) in entries.iter().zip(&parts) {
            self.0.insert(setting.key, part.to_string());
        }
        Ok(())
    }

    /// Reads `key=value` lines; bad lines keep the default.
    pub fn read(&mut self, file: &str) {
        for line in file.lines().filter(|l| !l.starts_with('#')) {
            if let Some((key, value)) = line.split_once('=') {
                let _ = self.set(key.trim(), value);
            }
        }
    }

    pub fn write(&self) -> String {
        let mut out = "# Crimson Tide. Edit here or in game with /crimsontide config\n".to_string();
        for setting in &TABLE {
            out += &format!("{}={}\n", setting.key, self.text(setting.key));
        }
        out
    }

    pub fn text(&self, key: &str) -> &str {
        self.0.get(key).map_or("", String::as_str)
    }

    pub fn integer(&self, key: &str) -> i64 {
        self.text(key).parse().unwrap_or(0)
    }

    pub fn decimal(&self, key: &str) -> f64 {
        self.text(key).parse().unwrap_or(0.0)
    }

    pub fn flag(&self, key: &str) -> bool {
        self.text(key) == "true"
    }

    pub fn ids(&self, key: &str) -> Vec<&str> {
        list(self.text(key)).collect()
    }

    /// Effect ids with their seconds; 0 when none is given.
    pub fn effects(&self, key: &str) -> Vec<(&str, u32)> {
        list(self.text(key))
            .map(|part| match part.split_once(':') {
                Some((id, seconds)) => (id, seconds.parse().unwrap_or(0)),
                None => (part, 0),
            })
            .collect()
    }

    pub fn loot(&self, key: &str) -> Vec<Loot> {
        list(self.text(key)).filter_map(parse_loot).collect()
    }

    pub fn tiers(&self) -> Vec<Tier> {
        (1..=3)
            .map(|i| Tier {
                players: self.integer(&format!("tier{i}_players")) as usize,
                chance: self.decimal(&format!("tier{i}_chance")),
                wave_mobs: self.integer(&format!("tier{i}_wave_mobs")) as usize,
                strength_bonus: self.decimal(&format!("tier{i}_strength_bonus")),
                rare_chance: self.decimal(&format!("tier{i}_rare_chance")),
            })
            .collect()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn settings_validate_save_and_reload() {
        let mut settings = Settings::default();
        for s in &TABLE {
            assert_eq!(check(s, s.fallback), Ok(()));
        }
        assert!(settings.set("tier1_players", "2").is_ok());
        assert!(settings.set("tier1_chance", "2").is_err());
        assert!(settings.set("elite_loot", "emerald:5-1").is_err());
        assert!(settings.set("start_title", "a\"b").is_err());
        assert!(settings.apply("general", "true|96").is_err());
        assert!(settings.apply("general", "false|64|1|13000|23000|false").is_ok());
        let mut copy = Settings::default();
        copy.read(&settings.write());
        assert_eq!(copy.integer("tier1_players"), 2);
        assert!(!copy.flag("enabled"));
        assert_eq!(copy.loot("champion_loot").len(), 2);
    }
}
