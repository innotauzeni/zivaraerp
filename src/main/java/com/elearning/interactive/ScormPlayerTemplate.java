package com.elearning.interactive;

/** The stand-alone SCORM 1.2 player for an exported interactive activity (one self-contained index.html). */
final class ScormPlayerTemplate {
    private ScormPlayerTemplate() {
    }

    static String manifest(String id, String title) {
        String t = xml(title);
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <manifest identifier="%s" version="1.0"
                  xmlns="http://www.imsproject.org/xsd/imscp_rootv1p1p2" xmlns:adlcp="http://www.adlnet.org/xsd/adlcp_rootv1p2"
                  xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
                  <metadata><schema>ADL SCORM</schema><schemaversion>1.2</schemaversion></metadata>
                  <organizations default="org"><organization identifier="org"><title>%s</title>
                    <item identifier="item" identifierref="res"><title>%s</title></item>
                  </organization></organizations>
                  <resources><resource identifier="res" type="webcontent" adlcp:scormtype="sco" href="index.html"><file href="index.html"/></resource></resources>
                </manifest>
                """.formatted(id, t, t);
    }

    static String player(String title, String definitionJson) {
        String safeJson = definitionJson.replace("</", "<\\/");
        return """
                <!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                <title>%s</title>
                <style>
                *{box-sizing:border-box}body{margin:0;font:16px/1.5 system-ui,Segoe UI,Roboto,sans-serif;background:#f5f6fb;color:#1f2433}
                .wrap{max-width:820px;margin:0 auto;padding:20px}.card{background:#fff;border-radius:14px;box-shadow:0 2px 10px #0001;padding:22px}
                h1{font-size:1.3rem;margin:0 0 12px}h2{font-size:1.15rem;margin:0 0 10px}.bar{height:6px;background:#e5e7f0;border-radius:4px;margin-bottom:16px}
                .bar i{display:block;height:100%%;background:#4f46e5;border-radius:4px;transition:width .3s}
                button{font:inherit;border:0;border-radius:10px;padding:10px 16px;cursor:pointer;background:#e8e9f3}button.p{background:#4f46e5;color:#fff}
                button:disabled{opacity:.5;cursor:default}.nav{display:flex;justify-content:space-between;margin-top:18px;gap:8px}
                .opt{display:flex;gap:10px;align-items:center;padding:10px 12px;border:2px solid #e5e7f0;border-radius:10px;margin:6px 0;cursor:pointer}
                .opt.sel{border-color:#4f46e5;background:#eef}.ok{color:#15803d}.no{color:#b91c1c}.fb{margin-top:12px;padding:10px 12px;border-radius:10px;background:#f1f5f9}
                input[type=text],select{font:inherit;padding:6px 8px;border:2px solid #d6d8e6;border-radius:8px}img{max-width:100%%;border-radius:10px;margin:8px 0}
                .row{display:flex;gap:8px;align-items:center;margin:6px 0}.row span{flex:1}.ord{display:flex;gap:6px;align-items:center;padding:8px 10px;border:2px solid #e5e7f0;border-radius:10px;margin:6px 0}
                .ord span{flex:1}.fc{perspective:800px;height:180px;cursor:pointer}.fc div{height:100%%;display:grid;place-items:center;text-align:center;padding:16px;border-radius:14px;background:#eef;font-size:1.1rem}
                iframe{width:100%%;aspect-ratio:16/9;border:0;border-radius:10px}.big{font-size:2.2rem;font-weight:800}
                </style></head><body><div class="wrap"><div class="card" id="app"></div></div>
                <script>
                var D=%s;
                var API=null;(function(){var w=window,n=0;while(w&&n<12){if(w.API){API=w.API;break}if(w.parent===w){if(w.opener&&w.opener.API){API=w.opener.API}break}w=w.parent;n++}})();
                if(!API&&window.opener){try{API=window.opener.API}catch(e){}}
                function sc(f,a,b){try{return API?API[f](a===undefined?"":a,b):""}catch(e){return""}}
                sc("LMSInitialize");if(sc("LMSGetValue","cmi.core.lesson_status")==="not attempted")sc("LMSSetValue","cmi.core.lesson_status","incomplete");
                var S=D.slides,i=0,ans={},done={},t0=Date.now();
                function esc(s){return String(s==null?"":s).replace(/[&<>"]/g,function(c){return{"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;"}[c]})}
                function graded(s){return ["mcq","truefalse","fillblank","match","order"].indexOf(s.type)>=0}
                function blanks(t){var r=[],m,re=/\\[([^\\[\\]]{1,120})\\]/g;while(m=re.exec(t))r.push(m[1].split("|").map(function(x){return x.trim()}));return r}
                function shuffle(a){a=a.slice();for(var k=a.length-1;k>0;k--){var j=Math.floor(Math.random()*(k+1));var x=a[k];a[k]=a[j];a[j]=x}return a}
                S.forEach(function(s){if(s.type==="match")s._r=shuffle(s.pairs.map(function(p){return p.right}));if(s.type==="order"&&!ans[s.id])ans[s.id]=shuffle(s.items)});
                function correct(s,a){if(s.type==="mcq"){var r=[];s.options.forEach(function(o,k){if(o.correct)r.push(k)});a=(a||[]).slice().sort();return JSON.stringify(a)===JSON.stringify(r)}
                 if(s.type==="truefalse")return a===s.answer;
                 if(s.type==="fillblank"){var b=blanks(s.text);a=a||[];return b.every(function(alts,k){var g=(a[k]||"").trim().replace(/\\s+/g," ");return alts.some(function(x){return s.caseSensitive?x===g:x.toLowerCase()===g.toLowerCase()})})}
                 if(s.type==="match"){a=a||[];return s.pairs.every(function(p,k){return a[k]===p.right})}
                 if(s.type==="order"){a=a||[];return s.items.every(function(x,k){return a[k]===x})}return true}
                function media(s){var h="";if(s.imageUrl)h+='<img src="'+esc(s.imageUrl)+'" alt="">';if(s.videoUrl)h+='<iframe src="'+esc(s.videoUrl)+'" allowfullscreen></iframe>';return h}
                function render(){var s=S[i],h='<div class="bar"><i style="width:'+((i+1)/S.length*100)+'%%"></i></div>';
                 if(s.title)h+="<h2>"+esc(s.title)+"</h2>";h+=media(s);
                 if(s.type==="content")h+="<div>"+esc(s.body).replace(/\\n/g,"<br>")+"</div>";
                 if(s.type==="mcq"){var multi=s.options.filter(function(o){return o.correct}).length>1;h+="<p><b>"+esc(s.question)+"</b>"+(multi?" <i>(choose all that apply)</i>":"")+"</p>";
                  s.options.forEach(function(o,k){var sel=(ans[s.id]||[]).indexOf(k)>=0;h+='<div class="opt'+(sel?" sel":"")+'" onclick="pick('+k+','+multi+')">'+(sel?"&#9673;":"&#9675;")+" "+esc(o.text)+"</div>"})}
                 if(s.type==="truefalse"){h+="<p><b>"+esc(s.statement)+"</b></p>";[true,false].forEach(function(v){h+='<div class="opt'+(ans[s.id]===v?" sel":"")+'" onclick="tf('+v+')">'+(v?"True":"False")+"</div>"})}
                 if(s.type==="fillblank"){var parts=s.text.split(/\\[[^\\[\\]]{1,120}\\]/),a=ans[s.id]||[];h+="<p>";parts.forEach(function(p,k){h+=esc(p);if(k<parts.length-1)h+='<input type="text" size="12" value="'+esc(a[k]||"")+'" oninput="fb('+k+',this.value)">'});h+="</p>"}
                 if(s.type==="match"){if(s.prompt)h+="<p>"+esc(s.prompt)+"</p>";var a2=ans[s.id]||[];s.pairs.forEach(function(p,k){h+='<div class="row"><span>'+esc(p.left)+'</span><select onchange="mt('+k+',this.value)"><option value="">Choose…</option>'+s._r.map(function(r){return'<option'+(a2[k]===r?" selected":"")+">"+esc(r)+"</option>"}).join("")+"</select></div>"})}
                 if(s.type==="order"){if(s.prompt)h+="<p>"+esc(s.prompt)+"</p>";ans[s.id].forEach(function(x,k){h+='<div class="ord"><span>'+(k+1)+". "+esc(x)+'</span><button onclick="mv('+k+',-1)">&#8593;</button><button onclick="mv('+k+',1)">&#8595;</button></div>'})}
                 if(s.type==="flashcards"){s._c=s._c||0;s._f=s._f||false;var c=s.cards[s._c];h+='<div class="fc" onclick="flip()"><div>'+esc(s._f?c.back:c.front)+'</div></div><div class="nav"><button onclick="card(-1)">&#8592;</button><span>'+(s._c+1)+" / "+s.cards.length+' &middot; tap to flip</span><button onclick="card(1)">&#8594;</button></div>'}
                 if(graded(s)&&done[s.id]!==undefined){h+='<div class="fb"><b class="'+(done[s.id]?"ok":"no")+'">'+(done[s.id]?"Correct!":"Not quite.")+"</b>"+(s.explanation?" "+esc(s.explanation):"")+"</div>"}
                 h+='<div class="nav"><button '+(i===0?"disabled":"")+' onclick="go(-1)">Back</button>';
                 if(graded(s)&&done[s.id]===undefined)h+='<button onclick="check()">Check</button>';
                 h+=i<S.length-1?'<button class="p" onclick="go(1)">Next</button>':'<button class="p" onclick="finish()">Finish</button>';h+="</div>";
                 document.getElementById("app").innerHTML=h}
                function pick(k,multi){var s=S[i],a=ans[s.id]||[];if(done[s.id]!==undefined)return;if(multi){var p=a.indexOf(k);p>=0?a.splice(p,1):a.push(k)}else a=[k];ans[s.id]=a;render()}
                function tf(v){if(done[S[i].id]!==undefined)return;ans[S[i].id]=v;render()}
                function fb(k,v){var a=ans[S[i].id]||[];a[k]=v;ans[S[i].id]=a}
                function mt(k,v){var a=ans[S[i].id]||[];a[k]=v;ans[S[i].id]=a}
                function mv(k,d){var a=ans[S[i].id],j=k+d;if(j<0||j>=a.length||done[S[i].id]!==undefined)return;var x=a[k];a[k]=a[j];a[j]=x;render()}
                function flip(){S[i]._f=!S[i]._f;render()}function card(d){var s=S[i];s._c=(s._c+d+s.cards.length)%%s.cards.length;s._f=false;render()}
                function check(){var s=S[i];done[s.id]=correct(s,ans[s.id]);render()}
                function go(d){i=Math.max(0,Math.min(S.length-1,i+d));render()}
                function finish(){var g=S.filter(graded),ok=g.filter(function(s){return correct(s,ans[s.id])}).length,pct=g.length?Math.round(ok*100/g.length):100,pass=pct>=(D.passMark||0);
                 sc("LMSSetValue","cmi.core.score.raw",String(pct));sc("LMSSetValue","cmi.core.score.min","0");sc("LMSSetValue","cmi.core.score.max","100");
                 sc("LMSSetValue","cmi.core.lesson_status",g.length?(pass?"passed":"failed"):"completed");
                 var sec=Math.round((Date.now()-t0)/1000),hh=Math.floor(sec/3600),mm=Math.floor(sec%%3600/60),ss=sec%%60;sc("LMSSetValue","cmi.core.session_time",(hh<10?"0":"")+hh+":"+(mm<10?"0":"")+mm+":"+(ss<10?"0":"")+ss);
                 sc("LMSCommit");
                 document.getElementById("app").innerHTML='<h1>'+(pass?"Well done!":"Keep practising")+'</h1><p class="big '+(pass?"ok":"no")+'">'+pct+'%%</p><p>'+ok+" of "+g.length+" correct"+(D.passMark?" &middot; pass mark "+D.passMark+"%%":"")+'</p><div class="nav"><button onclick="ans={};done={};i=0;S.forEach(function(s){if(s.type===\\'order\\')ans[s.id]=shuffle(s.items)});render()">Try again</button><button class="p" onclick="sc(\\'LMSFinish\\')">Close</button></div>'}
                window.addEventListener("beforeunload",function(){sc("LMSCommit");sc("LMSFinish")});
                render();
                </script></body></html>
                """.formatted(xml(title), safeJson);
    }

    private static String xml(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
