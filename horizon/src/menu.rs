//! The admin menu as vanilla dialogs, so no client mod is needed. Values are written as
//! SNBT strings; the settings refuse quotes and backslashes in text.
use crate::settings::{CATEGORIES, Settings};
use crate::table::TABLE;

fn title(category: &str) -> String {
    let mut chars = category.chars();
    chars.next().map(|c| c.to_ascii_uppercase()).into_iter().chain(chars).collect()
}

fn button(label: &str, command: &str) -> String {
    format!(r#"{{label:"{label}",action:{{type:"minecraft:run_command",command:"/{command}"}}}}"#)
}

fn dialog(title: &str, actions: &[String], inputs: &str) -> String {
    format!(
        r#"{{type:"minecraft:multi_action",title:"{title}",columns:2,{inputs}actions:[{}],exit_action:{{label:"Close"}}}}"#,
        actions.join(",")
    )
}

pub fn main(active: bool) -> String {
    let mut actions: Vec<String> = CATEGORIES
        .iter()
        .map(|c| button(&title(c), &format!("crimsontide config open {c}")))
        .collect();
    actions.push(button("Start a tide here", "crimsontide start"));
    actions.push(button("Stop all tides", "crimsontide stop"));
    actions.push(button("Reset to defaults", "crimsontide config reset"));
    let suffix = if active { " (tide active)" } else { "" };
    dialog(&format!("Crimson Tide settings{suffix}"), &actions, "")
}

pub fn category(settings: &Settings, category: &str) -> String {
    let entries: Vec<_> = TABLE.iter().filter(|s| s.category == category).collect();
    let inputs: Vec<String> = entries
        .iter()
        .map(|s| {
            format!(
                r#"{{type:"minecraft:text",key:"{}",label:"{}",initial:"{}",max_length:256,width:300}}"#,
                s.key,
                s.key.replace('_', " "),
                settings.text(s.key)
            )
        })
        .collect();
    let template: Vec<String> = entries.iter().map(|s| format!("$({})", s.key)).collect();
    let save = format!(
        r#"{{label:"Save",action:{{type:"minecraft:dynamic/run_command",template:"crimsontide config apply {category} {}"}}}}"#,
        template.join("|")
    );
    dialog(
        &title(category),
        &[save, button("Back", "crimsontide config")],
        &format!("inputs:[{}],", inputs.join(",")),
    )
}
