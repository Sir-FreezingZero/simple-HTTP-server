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
            + ":root{color-scheme:light dark;--b:#fff;--s:#efefef;--l:#c9c9c9;--t:#000;--d:#5c5c5c;--w:#b3130b}"
            + "@media(prefers-color-scheme:dark){:root{--b:#000;--s:#1c1c1c;--l:#3a3a3a;--t:#f2f2f2;--d:#a0a0a0;--w:#ff7a70}}"
            + "*{box-sizing:border-box}body{margin:0 auto;max-width:1040px;padding:0 16px 40px;background:var(--b);color:var(--t);font:14px/1.4 Roboto,system-ui,sans-serif}"
            + "a{color:inherit;text-decoration:none}a:hover{text-decoration:underline;text-underline-offset:3px}"
            + ".top{display:flex;gap:12px;align-items:center;padding:14px 0 10px}nav{flex:1;min-width:0;font:700 22px/1.2 'Roboto Condensed','Arial Narrow',Roboto,system-ui,sans-serif;overflow-wrap:anywhere}nav a:not(:last-child),nav i{color:var(--d)}nav i{font-style:normal;padding:0 6px;font-weight:400}"
            + ".bar{display:flex;flex-wrap:wrap;gap:0;border:1px solid var(--t)}"
            + "button,.b,input{font:inherit;color:var(--t);background:none;border:0;border-radius:0;padding:0 12px;height:36px;line-height:36px}"
            + "button,.b{cursor:pointer;font-weight:500}button:hover,.b:hover{background:var(--t);color:var(--b);text-decoration:none}"
            + ".bar>*+*{border-left:1px solid var(--l)}.bar input{flex:1 1 130px;min-width:0}"
            + ":focus-visible{outline:2px solid var(--t);outline-offset:2px}.bar :focus-visible,td :focus-visible{outline-offset:-2px}"
            + "table{width:100%;border-collapse:collapse}th{text-align:left;font-weight:400;font-size:12px;color:var(--d)}"
            + "th button{all:unset;cursor:pointer}th button:hover{all:unset;cursor:pointer;color:var(--t)}th button:focus-visible{outline:2px solid var(--t)}"
            + "th,td{padding:0 8px 0 0;height:38px;border-bottom:1px solid var(--l)}th{height:30px}tbody tr:hover td{background:var(--s)}"
            + "td:first-child{overflow-wrap:anywhere;padding-left:0}td:first-child a{display:block;padding:7px 0}"
            + ".n{text-align:right;white-space:nowrap;color:var(--d);font-variant-numeric:tabular-nums}.f{font-weight:700}"
            + ".x{padding:0}.x button,.x .b{display:inline-block;height:30px;line-height:30px;padding:0 9px;font-size:13px;color:var(--t)}.x button:hover,.x .b:hover{color:var(--b)}"
            + "#m{min-height:28px;line-height:28px;color:var(--d)}.e{color:var(--w)}#m.e{font-weight:500}"
            + "body.drag{box-shadow:inset 0 0 0 4px var(--t);min-height:100vh}"
            + "form.in{max-width:320px;margin:20vh auto 0;display:grid;gap:10px}form.in h1{font:700 28px/1.1 'Roboto Condensed','Arial Narrow',Roboto,system-ui,sans-serif;margin:0}"
            + ".in label{color:var(--d)}.in input{border:1px solid var(--t);height:44px;font-size:16px}.in button{background:var(--t);color:var(--b);height:44px}.in button:hover{opacity:.85}"
            + "@media(max-width:560px){.bar input{flex-basis:100%}.bar input+*{border-left:0}.bar>*{border-top:1px solid var(--l)}.bar>:first-child{border-top:0}.bar .b,.bar button{flex:1;text-align:center}.t{display:none}.x button,.x .b{padding:0 7px}}";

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

    static String login(String error, String nonce) {
        StringBuilder b = head("Sign in", nonce);
        b.append("<body><form class=in method=post action='?login'><h1>Sign in</h1>")
                .append("<label for=p>The password is on the phone that is sharing.</label>")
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
        b.append("<body><div class=top><nav aria-label=Path><a href='/'>").append(Names.html(o.title)).append("</a>");
        for (int i = 0; i < path.size(); i++) {
            b.append("<i>/</i><a href='").append(Names.href(path.subList(0, i + 1), true)).append("'>")
                    .append(Names.html(path.get(i))).append("</a>");
        }
        b.append("</nav>");
        if (!o.local) b.append("<form method=post action='?logout'><button>Sign out</button></form>");
        b.append("</div><div class=bar><input id=q type=search placeholder=Filter aria-label=Filter>");
        if (up) b.append("<button id=up>Upload</button><input id=fi type=file multiple hidden><button id=mk>New folder</button>");
        if (!o.local) b.append("<a class=b href='?zip'>ZIP</a>");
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
                b.append("<a class=b href=\"./").append(u).append(e.dir ? "?zip" : "?dl").append("\" aria-label=\"Download ").append(n).append("\">Save</a>");
            }
        }
        b.append("</tbody></table>");
        if (items.isEmpty()) b.append("<p>This folder is empty.</p>");
        return b.append("<script nonce=").append(nonce).append('>').append(JS).append("</script>").toString();
    }
}
