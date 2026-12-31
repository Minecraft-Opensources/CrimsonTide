//! Game-independent rules, the same as the Fabric version's `Rules`.

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Tier {
    pub players: usize,
    pub chance: f64,
    pub wave_mobs: usize,
    pub strength_bonus: f64,
    pub rare_chance: f64,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Rarity {
    Elite,
    Champion,
    Nightlord,
}

impl Rarity {
    pub const ALL: [Rarity; 3] = [Rarity::Elite, Rarity::Champion, Rarity::Nightlord];

    pub fn key(self) -> &'static str {
        match self {
            Rarity::Elite => "elite",
            Rarity::Champion => "champion",
            Rarity::Nightlord => "nightlord",
        }
    }
}

/// The highest tier whose player requirement is met.
pub fn tier_for(tiers: &[Tier], players: usize) -> Option<Tier> {
    tiers
        .iter()
        .filter(|tier| players >= tier.players)
        .max_by_key(|tier| tier.players)
        .copied()
}

/// Groups players linked by chains no longer than `radius`, as lists of indexes.
pub fn groups(players: &[(f64, f64)], radius: f64) -> Vec<Vec<usize>> {
    let mut groups = Vec::new();
    let mut seen = vec![false; players.len()];
    for start in 0..players.len() {
        if seen[start] {
            continue;
        }
        seen[start] = true;
        let mut group = vec![start];
        let mut next = 0;
        while next < group.len() {
            let a = players[group[next]];
            for (j, b) in players.iter().enumerate() {
                if !seen[j] && (a.0 - b.0).hypot(a.1 - b.1) <= radius {
                    seen[j] = true;
                    group.push(j);
                }
            }
            next += 1;
        }
        groups.push(group);
    }
    groups
}

pub fn since_start(time: i64, start: i64) -> i64 {
    (time - start).rem_euclid(24_000)
}

/// The window may wrap past the end of the game day.
pub fn is_night(time: i64, start: i64, end: i64) -> bool {
    since_start(time, start) < since_start(end, start)
}

/// `cooldown` quiet nights must pass after a tide.
pub fn off_cooldown(last: Option<i64>, today: i64, cooldown: i64) -> bool {
    last.is_none_or(|last| today < last || today - last > cooldown)
}

/// Both rolls are in [0, 1).
pub fn rarity(
    rare_roll: f64,
    kind_roll: f64,
    rare_chance: f64,
    nightlord_available: bool,
    nightlord_share: f64,
    champion_share: f64,
) -> Option<Rarity> {
    if rare_roll >= rare_chance {
        None
    } else if nightlord_available && kind_roll < nightlord_share {
        Some(Rarity::Nightlord)
    } else if kind_roll < nightlord_share + champion_share {
        Some(Rarity::Champion)
    } else {
        Some(Rarity::Elite)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn tiers_groups_and_nights() {
        let small = Tier { players: 3, chance: 0.15, wave_mobs: 2, strength_bonus: 0.25, rare_chance: 0.05 };
        let big = Tier { players: 8, ..small };
        assert_eq!(tier_for(&[big, small], 2), None);
        assert_eq!(tier_for(&[big, small], 7), Some(small));
        assert_eq!(tier_for(&[big, small], 8), Some(big));
        let players = [(0.0, 0.0), (1000.0, 0.0), (90.0, 0.0), (180.0, 0.0)];
        assert_eq!(groups(&players, 96.0), vec![vec![0, 2, 3], vec![1]]);
        assert!(!is_night(12_999, 13_000, 23_000));
        assert!(is_night(37_000, 13_000, 23_000));
        assert!(!is_night(23_000, 13_000, 23_000));
        assert!(!off_cooldown(Some(5), 7, 2));
        assert!(off_cooldown(Some(5), 8, 2));
        assert_eq!(rarity(0.5, 0.0, 0.1, true, 0.1, 0.25), None);
        assert_eq!(rarity(0.0, 0.05, 0.1, true, 0.1, 0.25), Some(Rarity::Nightlord));
        assert_eq!(rarity(0.0, 0.05, 0.1, false, 0.1, 0.25), Some(Rarity::Champion));
        assert_eq!(rarity(0.0, 0.9, 0.1, true, 0.1, 0.25), Some(Rarity::Elite));
    }
}
