use futures_util::{SinkExt, StreamExt};
use log::{error, info, warn};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::sync::Arc;
use tokio::net::{TcpListener, TcpStream};
use tokio::sync::{mpsc, RwLock};
use tokio_tungstenite::tungstenite::Message;

type Tx = mpsc::UnboundedSender<Message>;
type Clients = Arc<RwLock<HashMap<u64, Tx>>>;

#[derive(Debug, Serialize, Deserialize)]
struct HeartRateData {
    heart_rate: u32,
    timestamp: u64,
    device_id: String,
}

static NEXT_ID: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(1);

#[tokio::main]
async fn main() {
    env_logger::Builder::from_env(env_logger::Env::default().default_filter_or("info")).init();

    let addr = "0.0.0.0:8017";
    let listener = TcpListener::bind(addr).await.expect("failed to bind");
    info!("Heart Rate WebSocket server listening on {}", addr);

    let clients: Clients = Arc::new(RwLock::new(HashMap::new()));

    while let Ok((stream, peer)) = listener.accept().await {
        info!("New TCP connection from {}", peer);
        let clients = clients.clone();
        tokio::spawn(handle_connection(stream, clients));
    }
}

async fn handle_connection(stream: TcpStream, clients: Clients) {
    let ws = match tokio_tungstenite::accept_async(stream).await {
        Ok(ws) => ws,
        Err(e) => {
            error!("WebSocket handshake failed: {}", e);
            return;
        }
    };

    let id = NEXT_ID.fetch_add(1, std::sync::atomic::Ordering::Relaxed);
    let (tx, mut rx) = mpsc::unbounded_channel();
    clients.write().await.insert(id, tx);
    info!("[{}] connected", id);

    let (mut ws_tx, mut ws_rx) = ws.split();

    let send_task = tokio::spawn(async move {
        while let Some(msg) = rx.recv().await {
            if ws_tx.send(msg).await.is_err() {
                break;
            }
        }
    });

    while let Some(Ok(msg)) = ws_rx.next().await {
        if let Message::Text(text) = &msg {
            match serde_json::from_str::<HeartRateData>(text) {
                Ok(data) => {
                    info!("[{}] heart_rate={} bpm", id, data.heart_rate);
                    let forward = Message::Text(text.clone());
                    let map = clients.read().await;
                    for (&cid, tx) in map.iter() {
                        if cid != id {
                            let _ = tx.send(forward.clone());
                        }
                    }
                }
                Err(_) => warn!("[{}] unknown message: {}", id, text),
            }
        }
    }

    clients.write().await.remove(&id);
    send_task.abort();
    info!("[{}] disconnected", id);
}
