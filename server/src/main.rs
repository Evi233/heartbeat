use futures_util::{SinkExt, StreamExt};
use log::{error, info, warn};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::Arc;
use tokio::net::{TcpListener, TcpStream};
use tokio::sync::{mpsc, RwLock};
use tokio_tungstenite::tungstenite::Message;

type Tx = mpsc::UnboundedSender<Message>;
type Clients = Arc<RwLock<HashMap<u64, Tx>>>;

static NEXT_ID: AtomicU64 = AtomicU64::new(1);

#[derive(Debug, Serialize, Deserialize)]
struct HeartRateData {
    heart_rate: u32,
    timestamp: u64,
    device_id: String,
}

#[tokio::main]
async fn main() {
    env_logger::Builder::from_env(env_logger::Env::default().default_filter_or("info")).init();

    let addr = "0.0.0.0:8017";
    let listener = TcpListener::bind(addr).await.expect("failed to bind");
    info!("Heart Rate WS server listening on {}", addr);

    let clients: Clients = Arc::new(RwLock::new(HashMap::new()));

    while let Ok((stream, peer)) = listener.accept().await {
        info!("TCP connection from {}", peer);
        tokio::spawn(handle(stream, clients.clone()));
    }
}

async fn handle(raw: TcpStream, clients: Clients) {
    let ws = match tokio_tungstenite::accept_async(raw).await {
        Ok(ws) => ws,
        Err(e) => {
            error!("handshake failed: {}", e);
            return;
        }
    };

    let id = NEXT_ID.fetch_add(1, Ordering::Relaxed);
    let (tx, mut rx) = mpsc::unbounded_channel();
    clients.write().await.insert(id, tx);
    info!("[{}] connected", id);

    let (mut sink, mut stream) = ws.split();

    let send_task = tokio::spawn(async move {
        while let Some(msg) = rx.recv().await {
            if sink.send(msg).await.is_err() {
                break;
            }
        }
    });

    while let Some(Ok(msg)) = stream.next().await {
        if let Message::Text(ref text) = msg {
            match serde_json::from_str::<HeartRateData>(text) {
                Ok(d) => {
                    info!("[{}] hr={} bpm", id, d.heart_rate);
                    let fwd = Message::Text(text.clone());
                    let map = clients.read().await;
                    for (&cid, tx) in map.iter() {
                        if cid != id {
                            let _ = tx.send(fwd.clone());
                        }
                    }
                }
                Err(_) => warn!("[{}] unknown: {}", id, text),
            }
        }
    }

    clients.write().await.remove(&id);
    send_task.abort();
    info!("[{}] disconnected", id);
}
