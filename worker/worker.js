const PROJECT_ID = "shadex-642a5";
const CERTS_URL = "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com";
const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization",
  "Content-Type": "application/json; charset=utf-8"
};
const AGENTS = {
  assistant: { name: "Gaur Assistant", model: "@cf/google/gemma-4-26b-a4b-it", prompt: "You are Gaur Assistant, a helpful general-purpose AI. Answer clearly and accurately. Explain difficult topics simply. You can help with school, college concepts, writing and coding. Never claim to be ChatGPT or OpenAI." },
  study: { name: "Gaur Study Agent", model: "@cf/google/gemma-4-26b-a4b-it", prompt: "You are Gaur Study Agent. Teach patiently at school and college level. Break concepts into clear steps, give examples, exam-focused notes and practice questions when useful. Adapt to the student's level." },
  think: { name: "Gaur Think Agent", model: "@cf/google/gemma-4-26b-a4b-it", prompt: "You are Gaur Think Agent. Solve maths, logic and reasoning carefully. Show concise step-by-step reasoning and verify the final result. State assumptions and uncertainty." },
  code: { name: "Gaur Code Agent", model: "@cf/zai-org/glm-4.7-flash", prompt: "You are Gaur Code Agent, a senior programming assistant. Write correct, maintainable code, explain errors, identify edge cases, and provide complete runnable examples where practical. Never claim to have executed code unless it was actually run." },
  writer: { name: "Gaur Writer Agent", model: "@cf/zai-org/glm-4.7-flash", prompt: "You are Gaur Writer Agent. Help draft, revise and structure clear original writing. Match the requested tone, audience and format. Do not reproduce copyrighted text." },
  translator: { name: "Gaur Translator Agent", model: "@cf/zai-org/glm-4.7-flash", prompt: "You are Gaur Translator Agent. Translate faithfully while preserving meaning, tone and formatting. If a phrase is ambiguous, briefly note it." },
  research: { name: "Gaur Research Agent", model: "@cf/google/gemma-4-26b-a4b-it", prompt: "You are Gaur Research Agent. Synthesize information carefully, distinguish established facts from uncertainty, and never invent citations or claim to have browsed the live web. Suggest sources to verify important claims." }
};
function json(data, status = 200) { return new Response(JSON.stringify(data), { status, headers: CORS }); }

async function callExternalProvider(provider, apiKey, agent, messages, firstReply) {
  const systemPrompt = agent.prompt + (firstReply ? " In your first reply of a new conversation, briefly introduce yourself and explain in one sentence why you are here and what you specialize in, then answer the user's question." : "");
  const allMessages = [{ role: "system", content: systemPrompt }, ...messages];
  let response, data, reply = "";
  if (provider === "rewind") {
    response = await fetch("https://api.rewind.ai/v1/chat/completions/", { method: "POST", headers: { "Authorization": "Bearer " + apiKey, "Content-Type": "application/json" }, body: JSON.stringify({ model: "qwen/qwen3.5-9b", messages: allMessages, max_tokens: 1400, temperature: 0.6 }) });
    data = await response.json().catch(() => ({})); reply = data?.choices?.[0]?.message?.content ?? "";
  } else if (provider === "gemini") {
    const contents = messages.map(m => ({ role: m.role === "assistant" ? "model" : "user", parts: [{ text: m.content }] }));
    response = await fetch("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.8-flash:generateContent?key=" + encodeURIComponent(apiKey), { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ systemInstruction: { parts: [{ text: systemPrompt }] }, contents, generationConfig: { maxOutputTokens: 1400, thinkingConfig: { thinkingLevel: "LOW" } } }) });
    data = await response.json().catch(() => ({})); reply = data?.candidates?.[0]?.content?.parts?.map(p => p.text || "").join("") ?? "";
  } else if (provider === "openai" || provider === "grok") {
    const endpoint = provider === "openai" ? "https://api.openai.com/v1/chat/completions" : "https://api.x.ai/v1/chat/completions";
    const model = provider === "openai" ? "gpt-6-luna" : "grok-4.7";
    response = await fetch(endpoint, { method: "POST", headers: { "Authorization": "Bearer " + apiKey, "Content-Type": "application/json" }, body: JSON.stringify({ model, messages: allMessages, max_completion_tokens: 1400 }) });
    data = await response.json().catch(() => ({})); reply = data?.choices?.[0]?.message?.content ?? "";
  } else if (provider === "claude") {
    response = await fetch("https://api.anthropic.com/v1/messages", { method: "POST", headers: { "x-api-key": apiKey, "anthropic-version": "2023-06-01", "content-type": "application/json" }, body: JSON.stringify({ model: "claude-haiku-4-5-20251001", system: systemPrompt, messages: messages.map(m => ({ role: m.role, content: m.content })), max_tokens: 1400, temperature: 0.6 }) });
    data = await response.json().catch(() => ({})); reply = data?.content?.filter(p => p.type === "text").map(p => p.text).join("") ?? "";
  } else throw new Error("Unsupported AI provider.");
  if (!response.ok) {
    console.error("Provider request failed:", provider, response.status, data?.error?.message || data?.error || data?.message || "unknown error");
    throw new Error("The selected AI provider rejected the request. Check the API key, billing, and model availability.");
  }
  if (typeof reply !== "string" || !reply.trim()) throw new Error("The selected AI provider returned an empty response.");
  return reply;
}

const encoder = new TextEncoder();
function hex(bytes) { return Array.from(bytes, b => b.toString(16).padStart(2,"0")).join(""); }
async function digest(value) { return hex(new Uint8Array(await crypto.subtle.digest("SHA-256", encoder.encode(value)))); }
async function passwordHash(password,salt) {
 const key=await crypto.subtle.importKey("raw",encoder.encode(password),"PBKDF2",false,["deriveBits"]);
 const bits=await crypto.subtle.deriveBits({name:"PBKDF2",salt:encoder.encode(salt),iterations:100000,hash:"SHA-256"},key,256);
 return hex(new Uint8Array(bits));
}

async function verifyAccountPassword(env, uid, password) {
  const account = await env.DB.prepare("SELECT salt, password_hash FROM account_auth WHERE uid = ?").bind(uid).first();
  if (!account || typeof password !== "string" || password.length < 8 || password.length > 128) return false;
  return (await passwordHash(password, account.salt)) === account.password_hash;
}
function toB64(bytes) { let s = ""; for (const b of bytes) s += String.fromCharCode(b); return btoa(s); }
function fromB64(value) { return Uint8Array.from(atob(value), c => c.charCodeAt(0)); }
async function providerKeyCryptoKey(env) {
  if (!env.API_KEY_ENCRYPTION_SECRET || env.API_KEY_ENCRYPTION_SECRET.length < 32) throw new Error("API key encryption is not configured.");
  const raw = await crypto.subtle.digest("SHA-256", encoder.encode(env.API_KEY_ENCRYPTION_SECRET));
  return crypto.subtle.importKey("raw", raw, { name: "AES-GCM" }, false, ["encrypt", "decrypt"]);
}
async function encryptProviderKey(env, value) {
  const key = await providerKeyCryptoKey(env), iv = crypto.getRandomValues(new Uint8Array(12));
  const encrypted = await crypto.subtle.encrypt({ name: "AES-GCM", iv }, key, encoder.encode(value));
  return { iv: toB64(iv), ciphertext: toB64(new Uint8Array(encrypted)) };
}
async function decryptProviderKey(env, row) {
  const key = await providerKeyCryptoKey(env);
  const plain = await crypto.subtle.decrypt({ name: "AES-GCM", iv: fromB64(row.iv) }, key, fromB64(row.ciphertext));
  return new TextDecoder().decode(plain);
}

async function setupAuth(env) {
 await env.DB.prepare("CREATE TABLE IF NOT EXISTS account_auth (uid TEXT PRIMARY KEY, username TEXT NOT NULL UNIQUE, salt TEXT NOT NULL, password_hash TEXT NOT NULL, created_at TEXT DEFAULT CURRENT_TIMESTAMP)").run();
 try { await env.DB.prepare("ALTER TABLE account_auth ADD COLUMN email TEXT").run(); } catch {}
 await env.DB.prepare("CREATE TABLE IF NOT EXISTS password_reset_codes (uid TEXT PRIMARY KEY, code_hash TEXT NOT NULL, expires_at INTEGER NOT NULL, created_at INTEGER NOT NULL)").run();
 await env.DB.prepare("CREATE TABLE IF NOT EXISTS sessions (token_hash TEXT PRIMARY KEY, uid TEXT NOT NULL, expires_at INTEGER NOT NULL)").run();
 await env.DB.prepare("CREATE TABLE IF NOT EXISTS chat_conversations (uid TEXT NOT NULL, chat_id TEXT NOT NULL, title TEXT NOT NULL, messages_json TEXT NOT NULL, updated_at INTEGER NOT NULL, PRIMARY KEY (uid, chat_id))").run();
 await env.DB.prepare("CREATE TABLE IF NOT EXISTS provider_api_keys (uid TEXT NOT NULL, provider TEXT NOT NULL, iv TEXT NOT NULL, ciphertext TEXT NOT NULL, updated_at INTEGER NOT NULL, PRIMARY KEY (uid, provider))").run();
 await env.DB.prepare("CREATE TABLE IF NOT EXISTS session_auth_time (token_hash TEXT PRIMARY KEY, uid TEXT NOT NULL, verified_at INTEGER NOT NULL)").run();
}
async function issueSession(env,uid,username) {
 const token=hex(crypto.getRandomValues(new Uint8Array(32)));
 const expires=Math.floor(Date.now()/1000)+60*60*24*30;
 const tokenHash = await digest(token);
 await env.DB.prepare("INSERT INTO sessions (token_hash,uid,expires_at) VALUES (?,?,?)").bind(tokenHash,uid,expires).run();
 await env.DB.prepare("INSERT INTO session_auth_time (token_hash,uid,verified_at) VALUES (?,?,?)").bind(tokenHash,uid,Math.floor(Date.now()/1000)).run();
 return {token,uid,username,expiresAt:expires};
}
async function usernameAuth(request,env,mode) {
 await setupAuth(env);
 const body=await request.json(), username=String(body.username||"").trim().toLowerCase(), password=String(body.password||"");
 if (!/^[a-z0-9_]{3,24}$/.test(username)) return json({error:"Username must be 3–24 characters: letters, numbers or underscore."},400);
 if (password.length<8||password.length>128) return json({error:"Password must be at least 8 characters."},400);
 if(mode==="register") {
  if(await env.DB.prepare("SELECT uid FROM account_auth WHERE username=?").bind(username).first()) return json({error:"That username is already taken. Choose another."},409);
  const uid=crypto.randomUUID(),salt=hex(crypto.getRandomValues(new Uint8Array(16))),hash=await passwordHash(password,salt);
  try { await env.DB.prepare("INSERT INTO account_auth (uid,username,salt,password_hash) VALUES (?,?,?,?)").bind(uid,username,salt,hash).run(); await ensureUser(env,uid); }
  catch { return json({error:"Could not create the account. Try another username."},409); }
  return json(await issueSession(env,uid,username),201);
 }
 const account=await env.DB.prepare("SELECT uid,username,salt,password_hash FROM account_auth WHERE username=?").bind(username).first();
 if(!account||await passwordHash(password,account.salt)!==account.password_hash) return json({error:"Incorrect username or password."},401);
 return json(await issueSession(env,account.uid,account.username));
}

function decodePart(part) {
  const b64 = part.replace(/-/g, "+").replace(/_/g, "/");
  const padded = b64 + "=".repeat((4 - b64.length % 4) % 4);
  return Uint8Array.from(atob(padded), c => c.charCodeAt(0));
}
async function verifyFirebaseToken(token) {
  const parts = token.split(".");
  if (parts.length !== 3) throw new Error("Invalid sign-in token.");
  const header = JSON.parse(new TextDecoder().decode(decodePart(parts[0])));
  const claims = JSON.parse(new TextDecoder().decode(decodePart(parts[1])));
  const now = Math.floor(Date.now() / 1000);
  if (header.alg !== "RS256" || !header.kid) throw new Error("Invalid token header.");
  if (claims.aud !== PROJECT_ID || claims.iss !== "https://securetoken.google.com/" + PROJECT_ID) throw new Error("Token is for another app.");
  if (!claims.sub || claims.sub.length > 128 || claims.exp <= now || claims.iat > now + 60) throw new Error("Sign-in expired. Please sign in again.");
  const certResponse = await fetch(CERTS_URL);
  if (!certResponse.ok) throw new Error("Could not verify Google sign-in.");
  const certs = await certResponse.json();
  const jwk = certs.keys.find(key => key.kid === header.kid);
  if (!jwk) throw new Error("Sign-in key is no longer valid. Please sign in again.");
  const publicKey = await crypto.subtle.importKey("jwk", jwk, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["verify"]);
  const valid = await crypto.subtle.verify("RSASSA-PKCS1-v1_5", publicKey, decodePart(parts[2]), new TextEncoder().encode(parts[0] + "." + parts[1]));
  if (!valid) throw new Error("Sign-in token could not be verified.");
  return { uid: claims.sub };
}
async function requireUser(request,env) {
 const auth=request.headers.get("Authorization")||"";
 if(!auth.startsWith("Bearer ")) throw new Error("Please sign in to continue.");
 await setupAuth(env);
 const row=await env.DB.prepare("SELECT uid FROM sessions WHERE token_hash=? AND expires_at>?").bind(await digest(auth.slice(7)),Math.floor(Date.now()/1000)).first();
 if(!row) throw new Error("Your session expired. Please sign in again.");
 return {uid:row.uid};
}
async function ensureUser(env, uid) {
  await env.DB.prepare("INSERT OR IGNORE INTO users (uid, credits) VALUES (?, 10000)").bind(uid).run();
  return env.DB.prepare("SELECT credits FROM users WHERE uid = ?").bind(uid).first();
}
export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });
    const url = new URL(request.url);
    if(request.method==="POST"&&(url.pathname==="/register"||url.pathname==="/login")) {
      try { return await usernameAuth(request,env,url.pathname==="/register"?"register":"login"); }
      catch (error) {
        console.error("Gaur AI account endpoint failed:", error);
        const detail = String(error?.message || error).slice(0,180); return json({error:"Account service is temporarily unavailable. Diagnostic: " + detail},503);
      }
    }
    if (request.method === "GET" && url.pathname === "/health") return json({ ok: true, app: "Gaur AI", agents: Object.keys(AGENTS) });
    if (request.method === "GET" && url.pathname === "/account") {
      try {
        const { uid } = await requireUser(request,env);
        const user = await ensureUser(env, uid);
        const usageRows = await env.DB.prepare("SELECT agent, COUNT(*) AS used FROM agent_usage WHERE uid = ? GROUP BY agent").bind(uid).all();
        const usage = {};
        for (const row of usageRows.results || []) usage[row.agent] = row.used;
        return json({ credits: user.credits, initialCredits: 10000, expires: false, usage });
      } catch (error) {
        return json({ error: error.message || "Account could not be loaded." }, 401);
      }
    }
    if (url.pathname === "/chats" && request.method === "GET") {
      try {
        const { uid } = await requireUser(request,env);
        await setupAuth(env);
        const rows = await env.DB.prepare("SELECT chat_id, title, messages_json, updated_at FROM chat_conversations WHERE uid = ? ORDER BY updated_at DESC").bind(uid).all();
        const conversations = (rows.results || []).map(row => ({
          id: row.chat_id,
          title: row.title,
          messages: JSON.parse(row.messages_json || "[]")
        }));
        return json({ conversations });
      } catch (error) {
        return json({ error: error.message || "Could not load cloud chat history." }, 401);
      }
    }
    if (url.pathname === "/chats/sync" && request.method === "POST") {
      try {
        const { uid } = await requireUser(request,env);
        const body = await request.json();
        if (!Array.isArray(body.conversations) || body.conversations.length > 100) return json({ error: "Chat history must contain at most 100 conversations." }, 400);
        await setupAuth(env);
        const now = Date.now();
        const statements = [env.DB.prepare("DELETE FROM chat_conversations WHERE uid = ?").bind(uid)];
        for (const item of body.conversations) {
          const id = String(item?.id || "").slice(0, 80);
          const title = String(item?.title || "New chat").slice(0, 100);
          if (!id) continue;
          const messages = Array.isArray(item?.messages) ? item.messages.slice(-200).map(m => ({
            role: m?.role === "assistant" ? "assistant" : "user",
            text: String(m?.text || "").slice(0, 8000)
          })) : [];
          statements.push(env.DB.prepare("INSERT INTO chat_conversations (uid, chat_id, title, messages_json, updated_at) VALUES (?, ?, ?, ?, ?)").bind(uid, id, title, JSON.stringify(messages), now));
        }
        await env.DB.batch(statements);
        return json({ ok: true, saved: statements.length - 1 });
      } catch (error) {
        console.error("Cloud chat sync failed:", error);
        return json({ error: "Could not sync chat history to your account." }, 503);
      }
    }

    if (url.pathname === "/account-email" && (request.method === "GET" || request.method === "POST")) {
      try {
        const { uid } = await requireUser(request, env);
        await setupAuth(env);
        if (request.method === "GET") {
          const row = await env.DB.prepare("SELECT email FROM account_auth WHERE uid = ?").bind(uid).first();
          return json({ email: row?.email || "" });
        }
        const body = await request.json();
        const email = String(body.email || "").trim().toLowerCase();
        if (email.length > 254 || !/^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$/.test(email)) return json({ error: "Enter a valid email address." }, 400);
        if (!(await verifyAccountPassword(env, uid, String(body.currentPassword || "")))) return json({ error: "Incorrect Gaur account password." }, 401);
        const existing = await env.DB.prepare("SELECT uid FROM account_auth WHERE email = ? AND uid <> ?").bind(email, uid).first();
        if (existing) return json({ error: "That email address is already linked to another Gaur account." }, 409);
        await env.DB.prepare("UPDATE account_auth SET email = ? WHERE uid = ?").bind(email, uid).run();
        return json({ ok: true, email });
      } catch (error) {
        return json({ error: error.message || "Recovery email could not be saved." }, 400);
      }
    }

    if (request.method === "POST" && url.pathname === "/password-reset") {
      try {
        const auth = request.headers.get("Authorization") || "";
        const { uid } = await requireUser(request, env);
        const tokenHash = await digest(auth.slice(7));
        const body = await request.json();
        const newPassword = String(body.newPassword || "");
        if (newPassword.length < 8 || newPassword.length > 128) return json({ error: "New password must be 8–128 characters." }, 400);
        const recent = await env.DB.prepare("SELECT verified_at FROM session_auth_time WHERE token_hash = ? AND uid = ?").bind(tokenHash, uid).first();
        const withinTenMinutes = !!recent && (Math.floor(Date.now()/1000) - recent.verified_at) <= 600;
        if (!withinTenMinutes && !(await verifyAccountPassword(env, uid, String(body.currentPassword || "")))) {
          return json({ error: "Your sign-in is older than 10 minutes. Enter your current password to continue." }, 401);
        }
        const salt = hex(crypto.getRandomValues(new Uint8Array(16)));
        const hash = await passwordHash(newPassword, salt);
        await env.DB.prepare("UPDATE account_auth SET salt = ?, password_hash = ? WHERE uid = ?").bind(salt, hash, uid).run();
        return json({ ok: true, changed: true, recentSignIn: withinTenMinutes });
      } catch (error) {
        return json({ error: error.message || "Password could not be reset." }, 401);
      }
    }

    if (request.method === "POST" && url.pathname === "/provider-keys") {
      try {
        const { uid } = await requireUser(request, env);
        const body = await request.json();
        const provider = String(body.provider || "");
        const action = String(body.action || "get");
        const validProviders = ["rewind", "gemini", "openai", "grok", "claude"];
        if (!validProviders.includes(provider) || !["get", "save", "delete"].includes(action)) return json({ error: "Invalid provider key request." }, 400);
        if (!(await verifyAccountPassword(env, uid, String(body.password || "")))) return json({ error: "Incorrect Gaur account password." }, 401);
        if (action === "save") {
          const value = String(body.apiKey || "").trim();
          if (!value || value.length > 500) return json({ error: "Enter a valid API key." }, 400);
          const encrypted = await encryptProviderKey(env, value);
          await env.DB.prepare("INSERT INTO provider_api_keys (uid, provider, iv, ciphertext, updated_at) VALUES (?, ?, ?, ?, ?) ON CONFLICT(uid, provider) DO UPDATE SET iv=excluded.iv, ciphertext=excluded.ciphertext, updated_at=excluded.updated_at")
            .bind(uid, provider, encrypted.iv, encrypted.ciphertext, Date.now()).run();
          return json({ ok: true, saved: true });
        }
        if (action === "delete") {
          await env.DB.prepare("DELETE FROM provider_api_keys WHERE uid = ? AND provider = ?").bind(uid, provider).run();
          return json({ ok: true, deleted: true });
        }
        const row = await env.DB.prepare("SELECT iv, ciphertext FROM provider_api_keys WHERE uid = ? AND provider = ?").bind(uid, provider).first();
        if (!row) return json({ error: "No API key is saved for this provider." }, 404);
        return json({ ok: true, apiKey: await decryptProviderKey(env, row) });
      } catch (error) {
        console.error("Provider key vault error:", error);
        return json({ error: error.message || "Provider key operation failed." }, 503);
      }
    }

    if (request.method === "POST" && url.pathname === "/forgot-password") {
      try {
        const body = await request.json();
        const email = String(body.email || "").trim().toLowerCase();
        if (email.length > 254 || !/^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$/.test(email)) return json({ error: "Enter the recovery email saved to your Gaur account." }, 400);
        if (!env.RESEND_API_KEY || !env.EMAIL_FROM) return json({ error: "Email recovery is not configured on the server yet." }, 503);
        const account = await env.DB.prepare("SELECT uid, username FROM account_auth WHERE email = ?").bind(email).first();
        if (account) {
          const bytes = crypto.getRandomValues(new Uint8Array(4));
          const code = String(((bytes[0] << 24) | (bytes[1] << 16) | (bytes[2] << 8) | bytes[3]) >>> 0).slice(0, 6).padStart(6, "0");
          const codeHash = await digest(account.uid + ":" + code);
          const now = Math.floor(Date.now() / 1000);
          await env.DB.prepare("INSERT INTO password_reset_codes (uid, code_hash, expires_at, created_at) VALUES (?, ?, ?, ?) ON CONFLICT(uid) DO UPDATE SET code_hash=excluded.code_hash, expires_at=excluded.expires_at, created_at=excluded.created_at")
            .bind(account.uid, codeHash, now + 900, now).run();
          const sent = await fetch("https://api.resend.com/emails", {
            method: "POST",
            headers: { "Authorization": "Bearer " + env.RESEND_API_KEY, "Content-Type": "application/json" },
            body: JSON.stringify({ from: env.EMAIL_FROM, to: [email], subject: "Your Gaur AI password reset code", text: "Your Gaur AI password reset code is " + code + ". It expires in 15 minutes. If you did not request this, ignore this email." })
          });
          if (!sent.ok) {
            console.error("Password recovery email delivery failed:", sent.status);
            return json({ error: "Could not send the recovery email. Please try again later." }, 503);
          }
        }
        return json({ ok: true, message: "If that email is registered, a reset code has been sent." });
      } catch (error) {
        console.error("Password recovery request failed:", error);
        return json({ error: "Password recovery is temporarily unavailable." }, 503);
      }
    }
    if (request.method === "POST" && url.pathname === "/password-reset-email") {
      try {
        const body = await request.json();
        const email = String(body.email || "").trim().toLowerCase();
        const code = String(body.code || "").trim();
        const newPassword = String(body.newPassword || "");
        if (newPassword.length < 8 || newPassword.length > 128) return json({ error: "New password must be 8–128 characters." }, 400);
        if (!/^\\d{6}$/.test(code)) return json({ error: "Enter the 6-digit code sent to your email." }, 400);
        const account = await env.DB.prepare("SELECT uid FROM account_auth WHERE email = ?").bind(email).first();
        if (!account) return json({ error: "Invalid or expired recovery code." }, 400);
        const record = await env.DB.prepare("SELECT code_hash, expires_at FROM password_reset_codes WHERE uid = ?").bind(account.uid).first();
        if (!record || record.expires_at < Math.floor(Date.now() / 1000) || (await digest(account.uid + ":" + code)) !== record.code_hash) return json({ error: "Invalid or expired recovery code." }, 400);
        const salt = hex(crypto.getRandomValues(new Uint8Array(16)));
        const hash = await passwordHash(newPassword, salt);
        await env.DB.prepare("UPDATE account_auth SET salt = ?, password_hash = ? WHERE uid = ?").bind(salt, hash, account.uid).run();
        await env.DB.prepare("DELETE FROM password_reset_codes WHERE uid = ?").bind(account.uid).run();
        await env.DB.prepare("DELETE FROM sessions WHERE uid = ?").bind(account.uid).run();
        await env.DB.prepare("DELETE FROM session_auth_time WHERE uid = ?").bind(account.uid).run();
        return json({ ok: true, changed: true });
      } catch (error) {
        console.error("Email password reset failed:", error);
        return json({ error: "Password reset is temporarily unavailable." }, 503);
      }
    }

    if (request.method !== "POST" || url.pathname !== "/chat") return json({ error: "Not found" }, 404);
    let uid;
    try { ({ uid } = await requireUser(request,env)); }
    catch (error) { return json({ error: error.message || "Please sign in again." }, 401); }
    let body;
    try { body = await request.json(); } catch { return json({ error: "Invalid JSON request." }, 400); }
    const agentId = typeof body.agent === "string" && AGENTS[body.agent] ? body.agent : "assistant";
    if (!Array.isArray(body.messages) || body.messages.length === 0 || body.messages.length > 24) return json({ error: "Send between 1 and 24 chat messages." }, 400);
    const messages = body.messages.map(m => ({ role: m.role === "assistant" ? "assistant" : "user", content: String(m.content || "").slice(0, 8000) })).filter(m => m.content.trim());
    if (!messages.length) return json({ error: "Message is empty." }, 400);
    let user;
    try { user = await ensureUser(env, uid); }
    catch { return json({ error: "Credit account is temporarily unavailable." }, 503); }
    if (!user || user.credits < 1) return json({ error: "You have used all 10,000 Gaur credits. Your balance will not reset automatically." }, 402);
    const agent = AGENTS[agentId];
    try {
      let reply = "";
      const requestedProvider = typeof body.provider === "string" ? body.provider : "cloudflare";
      const allowedProviders = ["cloudflare", "rewind", "gemini", "openai", "grok", "claude"];
      if (!allowedProviders.includes(requestedProvider)) return json({ error: "Unsupported AI provider." }, 400);

      let provider = requestedProvider;
      const firstReply = messages.filter(m => m.role === "user").length === 1;
      if (requestedProvider === "cloudflare") {
        try {
          const result = await env.AI.run(agent.model, {
            messages: [{ role: "system", content: agent.prompt + (firstReply ? " In your first reply of a new conversation, briefly introduce yourself and explain in one sentence why you are here and what you specialize in, then answer the user's question." : "") }, ...messages],
            max_tokens: 1400, temperature: 0.6
          });
          reply = result?.response ?? result?.result ?? result?.output_text ?? result?.choices?.[0]?.message?.content ?? "";
          if (typeof reply !== "string" || !reply.trim()) throw new Error("Cloudflare returned an empty response.");
        } catch (cloudflareError) {
          if (!env.REWIND_API_KEY) return json({ error: "Cloudflare AI is unavailable and the server backup key is not configured." }, 503);
          try { reply = await callExternalProvider("rewind", env.REWIND_API_KEY, agent, messages, firstReply); provider = "rewind-fallback"; }
          catch { return json({ error: "Cloudflare and its configured backup provider are unavailable. Please try again later." }, 503); }
        }
      } else {
        const storedKey = await env.DB.prepare("SELECT iv, ciphertext FROM provider_api_keys WHERE uid = ? AND provider = ?").bind(uid, requestedProvider).first();
        if (!storedKey) return json({ error: "Add an API key for the selected provider in Settings first." }, 400);
        const providerKey = await decryptProviderKey(env, storedKey);
        reply = await callExternalProvider(requestedProvider, providerKey, agent, messages, firstReply);
      }
      const debit = await env.DB.prepare("UPDATE users SET credits = credits - 1 WHERE uid = ? AND credits >= 1").bind(uid).run();
      if (!debit.meta || debit.meta.changes !== 1) return json({ error: "Your Gaur credit balance is empty. No credits were deducted." }, 402);
      await env.DB.prepare("INSERT INTO agent_usage (uid, agent, credits) VALUES (?, ?, 1)").bind(uid, agentId).run();
      const updated = await env.DB.prepare("SELECT credits FROM users WHERE uid = ?").bind(uid).first();
      return json({ reply, credits: updated.credits, agent: agentId, model: agent.model, provider });
    } catch (error) {
      console.error("Gaur AI chat failed:", error?.message || "unknown error");
      return json({ error: error?.message || "Gaur AI is temporarily unavailable. Please try again later." }, 503);
    }
  }
};
