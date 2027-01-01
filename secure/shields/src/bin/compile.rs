// Adapt the existing repository's licensed EasyList, EasyPrivacy and uAssets subsets.
use adblock::{Engine, request::Request};
use std::{collections::BTreeSet,fs};

fn main() -> std::io::Result<()> {
    let mut rules = BTreeSet::new();
    for domain in fs::read_to_string("../../assets/domains.txt")?.lines() {
        if !domain.is_empty() { rules.insert(format!("||{domain}^")); }
    }
    for file in ["easylist", "ublock"] {
        for line in fs::read_to_string(format!("../../assets/{file}.txt"))?.lines() {
            if let Some((kind, v)) = line.split_once(' ') {
                rules.insert(match kind {
                    "D" => format!("||{v}^"),
                    "T" => format!("||{v}^$third-party"),
                    "A" => format!("@@||{v}^"),
                    "P" => v.to_owned(),
                    _ => continue,
                });
            }
        }
    }
    println!("Compiling {} unique network filters", rules.len());
    let engine = Engine::new_with_list_text(rules.into_iter().collect::<Vec<_>>().join("\n"));
    let data = engine.serialize();
    let mut verify = Engine::default();
    verify.deserialize(&data).expect("read back rules");
    for (url, expected) in [("https://ad.doubleclick.net/banner",true),("https://example.org/watch",false)] {
        for method in ["GET", "POST"] {
            let r = Request::new(url, "https://example.org/", "xmlhttprequest",method).unwrap();
            assert_eq!(verify.check_network_request(&r).should_block(),expected);
        }
    }
    fs::create_dir_all("../app/build/filters")?;
    fs::write("../app/build/filters/network.dat", data)
}
