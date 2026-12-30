namespace LAHistoricalMarkers.Web.Features.Auth;

internal static class AccountDeletionPage
{
    public static IResult Render(HttpContext context)
    {
        var headers = context.Response.Headers;
        headers.CacheControl = "no-store";
        headers["Referrer-Policy"] = "no-referrer";
        headers.ContentSecurityPolicy = "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'";
        return TypedResults.Content(Html, "text/html; charset=utf-8");
    }

    private const string Html = """
        <!doctype html>
        <html lang="en">
        <head>
          <meta charset="utf-8">
          <meta name="viewport" content="width=device-width, initial-scale=1">
          <title>Delete My Account · Louisiana Historical Markers</title>
          <style>
            body { margin:0; padding:clamp(16px,6vw,72px) 16px; background:#FAF6F0; color:#432812; font:16px/1.55 system-ui,sans-serif }
            main { max-width:540px; margin:auto; padding:clamp(20px,5vw,40px); background:#FFFFFF; border:1px solid #E5D9C7; border-radius:16px; overflow-wrap:anywhere }
            header { font:bold 13px system-ui; letter-spacing:.08em; text-transform:uppercase; padding-bottom:18px; border-bottom:1px solid #E5D9C7 }
            h1 { font: bold 30px/1.2 Georgia,serif; margin:24px 0 16px }
            p { color:#5c4736 }
            button { width:100%; padding:14px; margin-top:12px; font:inherit; font-weight:650; border:0; border-radius:9px; background:#432812; color:white; cursor:pointer }
            button:disabled { opacity:.55; cursor:default }
            #delete { background:#B91C1C }
            #cancel, aside { background:#FAF6F0; color:#432812 }
            aside, [role=alert]:not(:empty) { padding:16px; border-radius:10px; margin:16px 0 }
            [role=alert]:not(:empty) { color:#B91C1C; background:#fff1f1 }
            label { font-weight:600 }
            input { accent-color:#432812; width:18px; height:18px; vertical-align:middle }
            small { display:block; margin-top:8px; font-size:14px }
          </style>
        </head>
        <body>
        <main>
          <header>Louisiana Historical Markers</header>
          <section id="verify">
            <h1>Delete my account</h1>
            <p>Deletion immediately removes your account, passkey credentials, optional display name, sessions, push notification tokens, Authored tracking and review notices. This cannot be undone.</p>
            <p>Approved historical markers and photos stay in the public archive without a link to your account. You can choose whether to delete pending submissions after signing in.</p>
            <aside>Because anonymous accounts store no email address or password, verifying your passkey is required to delete your account. If you no longer have access to your passkey, we cannot verify ownership to delete the account (anonymous accounts store no email address or personal profile).</aside>
            <button id="login">Sign in with Passkey</button>
          </section>
          <section id="review" hidden>
            <h1 tabindex="-1">Review deletion</h1>
            <strong id="name"></strong>
            <p id="approved"></p>
            <p>Your approved submissions will remain in the public Louisiana Historical Markers archive, but will no longer be linked to your account.</p>
            <aside id="pendingBox">
              <label><input type="checkbox" id="pending" autocomplete="off"> Also delete my pending (unapproved) submissions</label>
              <small id="counts"></small>
              <small>Leave unchecked to keep pending submissions in the moderation queue without your account details. Deleting a pending marker also deletes its attached photos.</small>
            </aside>
            <div id="warning" role="alert" hidden>You are the only active administrator. Promote another admin before deleting your account.</div>
            <p>This action is permanent.</p>
            <button id="delete">Permanently Delete My Account</button>
            <button id="cancel">Cancel</button>
          </section>
          <section id="done" hidden>
            <h1 tabindex="-1">Account deleted</h1>
            <p id="result"></p>
            <p>You can now remove the saved passkey for Louisiana Historical Markers from your device’s password manager.</p>
          </section>
          <div role="alert" id="error"></div>
        </main>
        <script>
        (() => {
          const el = id => document.getElementById(id);
          let session;
          const error = message => el('error').textContent = message;
          if (!window.PublicKeyCredential || !navigator.credentials?.get) {
            el('login').disabled = true;
            error('Open this page in a browser that supports passkeys over HTTPS.');
            return;
          }

          function decode(value) {
            const base64 = value.replace(/-/g, '+').replace(/_/g, '/');
            return Uint8Array.from(atob(base64), c => c.charCodeAt(0));
          }
          function encode(buffer) {
            return btoa(String.fromCharCode(...new Uint8Array(buffer)))
              .replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
          }
          function parse(options) {
            if (PublicKeyCredential.parseRequestOptionsFromJSON)
              return PublicKeyCredential.parseRequestOptionsFromJSON(options);
            options.challenge = decode(options.challenge);
            for (const item of options.allowCredentials || []) item.id = decode(item.id);
            return options;
          }
          function assertion(key) {
            if (key.toJSON) return key.toJSON();
            const r = key.response;
            return {
              id:key.id, rawId:encode(key.rawId), type:key.type,
              authenticatorAttachment:key.authenticatorAttachment,
              clientExtensionResults:key.getClientExtensionResults(),
              response:{
                authenticatorData:encode(r.authenticatorData), clientDataJSON:encode(r.clientDataJSON),
                signature:encode(r.signature), userHandle:r.userHandle ? encode(r.userHandle) : null
              }
            };
          }
          async function request(path, method, body) {
            const headers = {};
            if (body) headers['Content-Type'] = 'application/json';
            if (session) headers.Authorization = 'Bearer ' + session.accessToken;
            const response = await fetch('/api/auth/' + path, {
              method, headers, body:JSON.stringify(body), cache:'no-store', redirect:'error'
            });
            if (!response.ok) throw response;
            if (path !== 'sessions/logout') return response.json();
          }
          async function logout() {
            try {
              if (session) await request('sessions/logout', 'POST', { refreshToken:session.refreshToken });
            } catch {
              error('Could not revoke the session. You can revoke all sessions in the app.');
            } finally {
              session = null;
              el('review').hidden = true;
              el('verify').hidden = false;
              el('login').focus();
            }
          }
          function blockAdmin(blocked) {
            el('warning').hidden = !blocked;
            el('delete').disabled = blocked;
          }
          el('login').onclick = async () => {
            el('login').disabled = true;
            error('');
            try {
              const options = await request('passkeys/login/options', 'POST', {});
              const key = await navigator.credentials.get({ publicKey:parse(JSON.parse(options.optionsJson)) });
              session = await request('passkeys/login/verify', 'POST', {
                challengeId:options.challengeId, credentialJson:JSON.stringify(assertion(key)),
                deviceLabel:'Account deletion'
              });
              const s = await request('me/deletion-summary', 'GET');
              el('name').textContent = s.displayName || 'Unnamed Explorer';
              el('approved').textContent = 'Approved markers: ' + s.approvedMarkersCount + ' · Approved photos: ' + s.approvedPhotosCount;
              el('pendingBox').hidden = (s.pendingMarkersCount + s.pendingPhotosCount) === 0;
              el('counts').textContent = 'Pending markers: ' + s.pendingMarkersCount + ' · Pending photos on approved markers: ' + s.pendingPhotosCount;
              el('pending').checked = false;
              blockAdmin(s.isSoleActiveAdmin);
              el('verify').hidden = true;
              el('review').hidden = false;
              el('review').querySelector('h1').focus();
            } catch {
              error('Could not verify your passkey or load your account. Please try again.');
              await logout();
            } finally { el('login').disabled = false; }
          };
          el('cancel').onclick = async () => {
            error('');
            el('delete').disabled = el('cancel').disabled = true;
            await logout();
            el('cancel').disabled = false;
          };
          el('delete').onclick = async () => {
            error('');
            el('delete').disabled = el('cancel').disabled = el('pending').disabled = true;
            try {
              const r = await request('me?deletePendingSubmissions=' + el('pending').checked, 'DELETE');
              session = null;
              el('result').textContent = 'Deleted pending markers: ' + r.deletedPendingMarkersCount +
                '. Deleted pending photos outside those markers: ' + r.deletedPendingPhotosCount +
                '. Anonymized approved markers: ' + r.anonymizedApprovedMarkersCount +
                '. Anonymized approved photos: ' + r.anonymizedApprovedPhotosCount + '.';
              el('review').hidden = true;
              el('done').hidden = false;
              el('done').querySelector('h1').focus();
            } catch (e) {
              if (e.status === 409) blockAdmin(true);
              else if (e.status === 401) {
                error('Your session expired. Please sign in again.');
                await logout();
              } else {
                error('Could not confirm deletion. Please try again.');
                el('delete').disabled = false;
              }
            } finally { el('cancel').disabled = el('pending').disabled = false; }
          };
        })();
        </script>
        </body>
        </html>
        """;
}
