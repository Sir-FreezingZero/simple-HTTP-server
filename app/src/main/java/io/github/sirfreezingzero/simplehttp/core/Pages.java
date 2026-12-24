package io.github.sirfreezingzero.simplehttp.core;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** The HTML other devices see. No outside resources; script and style run by nonce only. */
final class Pages {
    private Pages() {}

    static String policy(String nonce) {
        return "default-src 'none'; style-src 'nonce-" + nonce + "'; script-src 'nonce-" + nonce
                + "'; connect-src 'self'; img-src data:; form-action 'self'; base-uri 'none'; frame-ancestors 'none'";
    }

    private static final String CSS = ""
            + ":root{color-scheme:light dark;--b:#fff;--s:#f1f4f5;--l:#d6dcdf;--t:#15191c;--d:#59646b;--a:#0b6e4f;--w:#b3261e}"
            + "@media(prefers-color-scheme:dark){:root{--b:#101315;--s:#1a1f22;--l:#2c3338;--t:#e4e8ea;--d:#93a0a8;--a:#4cc38a;--w:#ff8a80}}"
            + "*{box-sizing:border-box}body{margin:0 auto;max-width:1000px;padding:8px 12px 32px;background:var(--b);color:var(--t);font:14px/1.4 system-ui,sans-serif}"
            + "a{color:inherit;text-decoration:none}a:hover{text-decoration:underline}"
            + "nav{padding:6px 0;font-size:15px;overflow-wrap:anywhere}nav a{color:var(--a)}nav i{color:var(--d);font-style:normal;padding:0 5px}"
            + ".bar{display:flex;flex-wrap:wrap;gap:6px;padding:4px 0 8px}"
            + "button,.b,input{font:inherit;color:var(--t);background:var(--s);border:1px solid var(--l);border-radius:4px;padding:5px 10px;min-height:32px}"
            + "button,.b{cursor:pointer}input{flex:1;min-width:120px}:focus-visible{outline:2px solid var(--a);outline-offset:1px}"
            + "table{width:100%;border-collapse:collapse}th{font-weight:500;color:var(--d);text-align:left;font-size:12px}"
            + "th button{all:unset;cursor:pointer}th button:focus-visible{outline:2px solid var(--a)}"
            + "th,td{padding:6px 6px;border-bottom:1px solid var(--l)}td:first-child{overflow-wrap:anywhere}td:first-child a{display:block}"
            + ".n{text-align:right;white-space:nowrap;color:var(--d);font-variant-numeric:tabular-nums}.f{font-weight:600}"
            + ".x button{padding:2px 7px;min-height:26px;font-size:12px}#m{min-height:20px;color:var(--d)}.e{color:var(--w)}"
            + "body.drag{outline:2px dashed var(--a);outline-offset:-6px}"
            + "form.in{max-width:300px;margin:18vh auto 0;display:grid;gap:8px}form.in h1{font-size:17px;margin:0}"
            + "@media(max-width:560px){.t{display:none}}";

    private static final String JS = ""
            + "const $=s=>document.querySelector(s),m=$('#m'),tb=$('tbody'),rows=()=>[...tb.rows];"
            + "document.querySelectorAll('[data-t]').forEach(e=>{const t=+e.dataset.t;if(t)e.textContent=new Date(t).toLocaleString([],{dateStyle:'medium',timeStyle:'short'})});"
            + "$('#q').oninput=e=>{const v=e.target.value.toLowerCase();rows().forEach(r=>r.hidden=!r.dataset.n.toLowerCase().includes(v))};"
            + "let last='n',dir=1;document.querySelectorAll('[data-s]').forEach(b=>b.onclick=()=>{const k=b.dataset.s;dir=k===last?-dir:1;last=k;"
            + "rows().sort((a,b)=>(b.dataset.d-a.dataset.d)||dir*(k==='n'?a.dataset.n.localeCompare(b.dataset.n,undefined,{numeric:true}):a.dataset[k]-b.dataset[k])).forEach(r=>tb.append(r))});"
            + "const say=(t,bad)=>{m.textContent=t;m.className=bad?'e':''};"
            + "const call=async(method,url)=>{try{const r=await fetch(url,{method,headers:{'X-SHS':'1'}});if(r.ok)location.reload();else say(await r.text(),1)}catch(e){say('Connection lost',1)}};"
            + "document.querySelectorAll('[data-del]').forEach(b=>b.onclick=()=>{const r=b.closest('tr');if(confirm('Delete '+r.dataset.n+'? This can\\u2019t be undone.'))call('DELETE',r.dataset.u)});"
            + "document.querySelectorAll('[data-ren]').forEach(b=>b.onclick=()=>{const r=b.closest('tr'),n=prompt('New name',r.dataset.n);if(n&&n!==r.dataset.n)call('POST',r.dataset.u+'?op=rename&name='+encodeURIComponent(n))});"
            + "const mk=$('#mk');if(mk)mk.onclick=()=>{const n=prompt('Folder name');if(n)call('POST','?op=mkdir&name='+encodeURIComponent(n))};"
            + "const up=$('#up');if(up){let busy=0;const send=async fs=>{if(busy||!fs.length)return;busy=1;let i=0,bad='';"
            + "for(const f of fs){i++;const err=await new Promise(ok=>{const x=new XMLHttpRequest;x.open('PUT',encodeURIComponent(f.name));"
            + "x.upload.onprogress=e=>say(i+'/'+fs.length+'  '+f.name+'  '+Math.floor(100*e.loaded/(e.total||1))+'%');"
            + "x.onload=()=>ok(x.status===201?'':x.responseText);x.onerror=()=>ok('Connection lost');x.send(f)});if(err){bad=f.name+': '+err;break}}"
            + "busy=0;if(bad)say(bad,1);else location.reload()};"
            + "up.onclick=()=>$('#fi').click();$('#fi').onchange=e=>send([...e.target.files]);"
            + "addEventListener('dragover',e=>{e.preventDefault();document.body.classList.add('drag')});"
            + "addEventListener('dragleave',e=>{if(!e.relatedTarget)document.body.classList.remove('drag')});"
            + "addEventListener('drop',e=>{e.preventDefault();document.body.classList.remove('drag');send([...e.dataTransfer.files])})}";

    private static StringBuilder head(String title, String nonce) {
        return new StringBuilder("<!doctype html><html lang=en><meta charset=utf-8>")
                .append("<meta name=viewport content='width=device-width,initial-scale=1'><link rel=icon href='data:,'><title>")
                .append(Names.html(title)).append("</title><style nonce=").append(nonce).append('>').append(CSS).append("</style>");
    }

    static String login(String title, String error, String nonce) {
        StringBuilder b = head("Sign in", nonce);
        b.append("<body><form class=in method=post action='?login'><h1>").append(Names.html(title)).append("</h1>")
                .append("<label for=p>Password, shown on the phone that is sharing</label>")
                .append("<input id=p name=password type=password autocomplete=current-password required autofocus>")
                .append("<button>Sign in</button>");
        if (error != null) b.append("<div class=e role=alert>").append(Names.html(error)).append("</div>");
        return b.append("</form>").toString();
    }

    static String listing(Options o, List<String> path, List<Store.Entry> items, String nonce) {
        boolean up = o.canUpload(), mod = o.canModify();
        SimpleDateFormat utc = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT);
        utc.setTimeZone(TimeZone.getTimeZone("UTC"));
        StringBuilder b = head(path.isEmpty() ? o.title : path.get(path.size() - 1), nonce);
        b.append("<body><nav aria-label=Path><a href='/'>").append(Names.html(o.title)).append("</a>");
        for (int i = 0; i < path.size(); i++) {
            b.append("<i>/</i><a href='").append(Names.href(path.subList(0, i + 1), true)).append("'>")
                    .append(Names.html(path.get(i))).append("</a>");
        }
        b.append("</nav><div class=bar><input id=q type=search placeholder=Filter aria-label=Filter>");
        if (up) b.append("<button id=up>Upload</button><input id=fi type=file multiple hidden><button id=mk>New folder</button>");
        if (!o.local) b.append("<a class=b href='?zip'>ZIP</a>");
        if (o.requirePassword && !o.local) b.append("<form method=post action='?logout'><button>Sign out</button></form>");
        b.append("</div><div id=m role=status></div><table><thead><tr><th><button data-s=n>Name</button><th class=n><button data-s=z>Size</button>")
                .append("<th class='n t'><button data-s=m>Modified</button>");
        b.append(o.local ? "" : "<th>").append("</thead><tbody>");
        for (Store.Entry e : items) {
            String u = Names.encode(e.name) + (e.dir ? "/" : ""), n = Names.html(e.name);
            // "./" keeps a name such as "a:b" from being read as a scheme
            b.append("<tr data-d=").append(e.dir ? 1 : 0).append(" data-n=\"").append(n).append("\" data-z=").append(e.size)
                    .append(" data-m=").append(e.modified).append(" data-u=\"./").append(u).append("\"><td><a ")
                    .append(e.dir ? "class=f " : "").append("href=\"./").append(u).append("\">").append(n).append(e.dir ? "/" : "").append("</a>")
                    .append("<td class=n>").append(e.dir ? "" : Names.size(e.size))
                    .append("<td class='n t' data-t=").append(e.modified).append('>')
                    .append(e.modified > 0 ? utc.format(new Date(e.modified)) : "");
            if (!o.local) {
                b.append("<td class='n x'>");
                if (mod) b.append("<button data-ren>Rename</button> <button data-del>Delete</button> ");
                b.append("<a class=b href=\"./").append(u).append(e.dir ? "?zip" : "?dl").append("\" aria-label=\"Download ").append(n).append("\">↓</a>");
            }
        }
        b.append("</tbody></table>");
        if (items.isEmpty()) b.append("<p>This folder is empty.</p>");
        return b.append("<script nonce=").append(nonce).append('>').append(JS).append("</script>").toString();
    }
}
