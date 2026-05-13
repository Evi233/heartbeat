use eframe::egui;
use futures_util::StreamExt;
use log::{error, info};
use serde::Deserialize;
use std::sync::{Arc, Mutex};
use tokio::runtime::Runtime;

#[derive(Debug, Deserialize)]
struct HeartRateData {
    heart_rate: u32,
    #[allow(dead_code)]
    timestamp: u64,
    #[allow(dead_code)]
    device_id: String,
}

struct App {
    heart_rate: Arc<Mutex<u32>>,
    connected: Arc<Mutex<bool>>,
    server_addr: String,
    rt: Arc<Runtime>,
    started: bool,
}

impl App {
    fn new(rt: Arc<Runtime>) -> Self {
        Self {
            heart_rate: Arc::new(Mutex::new(0)),
            connected: Arc::new(Mutex::new(false)),
            server_addr: "60.205.104.89:8017".to_string(),
            rt,
            started: false,
        }
    }

    fn start_ws(&mut self) {
        let hr = self.heart_rate.clone();
        let conn = self.connected.clone();
        let addr = self.server_addr.clone();
        self.started = true;

        self.rt.spawn(async move {
            let url = format!("ws://{}/ws", addr);
            info!("Connecting to {}", url);

            loop {
                match tokio_tungstenite::connect_async(&url).await {
                    Ok((ws, _)) => {
                        *conn.lock().unwrap() = true;
                        info!("Connected");

                        let (_, mut read) = ws.split();
                        while let Some(Ok(msg)) = read.next().await {
                            if let Ok(text) = msg.to_text() {
                                if let Ok(data) = serde_json::from_str::<HeartRateData>(text) {
                                    *hr.lock().unwrap() = data.heart_rate;
                                }
                            }
                        }
                        *conn.lock().unwrap() = false;
                        info!("Disconnected, reconnecting in 3s...");
                    }
                    Err(e) => {
                        error!("Connection failed: {}, retrying in 3s...", e);
                    }
                }
                tokio::time::sleep(std::time::Duration::from_secs(3)).await;
            }
        });
    }
}

impl eframe::App for App {
    fn update(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        let hr = *self.heart_rate.lock().unwrap();
        let connected = *self.connected.lock().unwrap();

        egui::CentralPanel::default().show(ctx, |ui| {
            ui.vertical_centered(|ui| {
                ui.add_space(20.0);
                ui.heading(egui::RichText::new("Heart Rate Live").size(32.0).color(egui::Color32::from_rgb(233, 30, 99)));

                ui.add_space(30.0);

                // Heart rate display
                let color = if hr > 0 {
                    egui::Color32::from_rgb(233, 30, 99)
                } else {
                    egui::Color32::GRAY
                };
                ui.label(egui::RichText::new(if hr > 0 { format!("{}", hr) } else { "--".to_string() }).size(120.0).color(color));
                ui.label(egui::RichText::new("BPM").size(24.0).color(egui::Color32::GRAY));

                ui.add_space(30.0);

                // Connection status
                let (status_text, status_color) = if connected {
                    ("● Connected", egui::Color32::from_rgb(76, 175, 80))
                } else if self.started {
                    ("● Reconnecting...", egui::Color32::from_rgb(255, 152, 0))
                } else {
                    ("● Disconnected", egui::Color32::GRAY)
                };
                ui.label(egui::RichText::new(status_text).size(16.0).color(status_color));

                ui.add_space(20.0);

                // Server address input
                ui.horizontal(|ui| {
                    ui.label("Server:");
                    ui.text_edit_singleline(&mut self.server_addr);
                });

                ui.add_space(10.0);

                if !self.started {
                    if ui.button(egui::RichText::new("Connect").size(18.0)).clicked() {
                        self.start_ws();
                    }
                }
            });
        });

        ctx.request_repaint_after(std::time::Duration::from_millis(200));
    }
}

fn main() {
    env_logger::Builder::from_env(env_logger::Env::default().default_filter_or("info")).init();

    let rt = Arc::new(Runtime::new().expect("failed to create tokio runtime"));

    let options = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_inner_size([400.0, 500.0])
            .with_title("Heart Rate Live"),
        ..Default::default()
    };

    let rt_clone = rt.clone();
    eframe::run_native(
        "Heart Rate Live",
        options,
        Box::new(move |_cc| Ok(Box::new(App::new(rt_clone)))),
    )
    .expect("failed to run eframe");
}
