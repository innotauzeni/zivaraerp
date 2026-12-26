package com.elearning.scorm;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.elearning.course.entity.Course;
import com.elearning.course.service.CourseService;
import com.elearning.storage.StorageService;

import tools.jackson.databind.json.JsonMapper;

/**
 * Builds a SCORM 1.2 package from a course: every section and lesson (notes, videos, quizzes) in one self-contained
 * player that reports progress and the quiz score to any LMS (Moodle, Canvas, Blackboard, Totara, another Zivara…).
 */
@Service
public class ScormExportService {
    private final JdbcTemplate jdbc;
    private final CourseService courses;
    private final StorageService storage;
    private final JsonMapper json;

    public ScormExportService(JdbcTemplate jdbc, CourseService courses, StorageService storage, JsonMapper json) {
        this.jdbc = jdbc;
        this.courses = courses;
        this.storage = storage;
        this.json = json;
    }

    public String fileName(Long courseId, String email) {
        Course c = courses.requireManageable(courseId, email);
        return c.getSlug() + "-scorm12.zip";
    }

    /** Writes the zip straight to the response (videos can be large). */
    public void write(Long courseId, String email, boolean includeVideos, OutputStream out) throws IOException {
        Course c = courses.requireManageable(courseId, email);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("title", c.getTitle());
        data.put("description", c.getDescription());
        List<String> videoKeys = new ArrayList<>();
        List<Map<String, Object>> sections = new ArrayList<>();
        for (Map<String, Object> s : jdbc.queryForList("SELECT id, title FROM course_sections WHERE course_id = ? ORDER BY sort_order, id", courseId)) {
            List<Map<String, Object>> lessons = new ArrayList<>();
            for (Map<String, Object> l : jdbc.queryForList("SELECT id, title, type, content, video_key FROM lessons WHERE section_id = ? ORDER BY sort_order, id", s.get("id"))) {
                Map<String, Object> lesson = new LinkedHashMap<>();
                lesson.put("id", l.get("id"));
                lesson.put("title", l.get("title"));
                String type = (String) l.get("type");
                lesson.put("type", type);
                lesson.put("text", l.get("content"));
                String vk = (String) l.get("video_key");
                if ("VIDEO".equals(type) && vk != null && includeVideos) {
                    String name = "videos/lesson-" + l.get("id") + ext(vk);
                    lesson.put("video", name);
                    videoKeys.add(vk + "|" + name);
                }
                if ("EMBED".equals(type)) lesson.put("url", l.get("content"));
                if ("QUIZ".equals(type)) lesson.put("quiz", quiz(((Number) l.get("id")).longValue(), null));
                lessons.add(lesson);
            }
            sections.add(Map.of("title", s.get("title"), "lessons", lessons));
        }
        // the final exam (if any) becomes the last section
        List<Map<String, Object>> exams = jdbc.queryForList("SELECT id FROM assessments WHERE course_id = ? AND type = 'EXAM' AND published = 1 ORDER BY id LIMIT 1", courseId);
        if (!exams.isEmpty()) {
            Map<String, Object> quiz = quiz(null, ((Number) exams.get(0).get("id")).longValue());
            if (quiz != null) sections.add(Map.of("title", "Final exam", "lessons", List.of(Map.of("id", "exam", "title", quiz.get("title"), "type", "QUIZ", "quiz", quiz))));
        }
        data.put("sections", sections);

        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            put(zip, "imsmanifest.xml", manifest(c, videoKeys));
            put(zip, "course.js", "window.COURSE = " + json.writeValueAsString(data) + ";\n");
            put(zip, "index.html", player(c.getTitle()));
            for (String kv : videoKeys) {
                String[] p = kv.split("\\|", 2);
                zip.putNextEntry(new ZipEntry(p[1]));
                try (InputStream in = storage.open(p[0])) { in.transferTo(zip); } catch (IOException e) { /* missing file: skip */ }
                zip.closeEntry();
            }
        }
    }

    private Map<String, Object> quiz(Long lessonId, Long assessmentId) {
        List<Map<String, Object>> a = lessonId != null
                ? jdbc.queryForList("SELECT id, title, pass_mark_percent FROM assessments WHERE lesson_id = ? LIMIT 1", lessonId)
                : jdbc.queryForList("SELECT id, title, pass_mark_percent FROM assessments WHERE id = ?", assessmentId);
        if (a.isEmpty()) return null;
        long id = ((Number) a.get(0).get("id")).longValue();
        List<Map<String, Object>> questions = new ArrayList<>();
        for (Map<String, Object> q : jdbc.queryForList("SELECT id, text, type, points, explanation FROM questions WHERE assessment_id = ? ORDER BY sort_order, id", id)) {
            List<Map<String, Object>> options = new ArrayList<>();
            for (Map<String, Object> o : jdbc.queryForList("SELECT text, correct FROM question_options WHERE question_id = ? ORDER BY sort_order, id", q.get("id"))) {
                options.add(Map.of("text", o.get("text"), "correct", Boolean.TRUE.equals(o.get("correct")) || Integer.valueOf(1).equals(o.get("correct"))));
            }
            Map<String, Object> qq = new LinkedHashMap<>();
            qq.put("text", q.get("text"));
            qq.put("multi", "MULTIPLE".equals(q.get("type")) || "MULTI".equals(q.get("type")) || options.stream().filter(o -> (Boolean) o.get("correct")).count() > 1);
            qq.put("points", q.get("points"));
            qq.put("explanation", q.get("explanation"));
            qq.put("options", options);
            questions.add(qq);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("title", a.get(0).get("title"));
        out.put("passMark", a.get(0).get("pass_mark_percent"));
        out.put("questions", questions);
        return out;
    }

    private static String manifest(Course c, List<String> videoKeys) {
        StringBuilder files = new StringBuilder("<file href=\"index.html\"/><file href=\"course.js\"/>");
        for (String kv : videoKeys) files.append("<file href=\"").append(kv.split("\\|", 2)[1]).append("\"/>");
        String title = xml(c.getTitle());
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <manifest identifier="zivara-course-%d" version="1.0"
                  xmlns="http://www.imsproject.org/xsd/imscp_rootv1p1p2" xmlns:adlcp="http://www.adlnet.org/xsd/adlcp_rootv1p2"
                  xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
                  <metadata><schema>ADL SCORM</schema><schemaversion>1.2</schemaversion></metadata>
                  <organizations default="org"><organization identifier="org"><title>%s</title>
                    <item identifier="item" identifierref="res"><title>%s</title><adlcp:masteryscore>50</adlcp:masteryscore></item>
                  </organization></organizations>
                  <resources><resource identifier="res" type="webcontent" adlcp:scormtype="sco" href="index.html">%s</resource></resources>
                </manifest>
                """.formatted(c.getId(), title, title, files);
    }

    private static String player(String title) {
        return """
                <!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
                <title>%s</title>
                <style>
                *{box-sizing:border-box}body{margin:0;font-family:Segoe UI,Roboto,Arial,sans-serif;color:#141726;background:#f6f7fb;display:flex;min-height:100vh}
                nav{width:290px;background:#fff;border-right:1px solid #e3e6ef;overflow:auto;padding:16px}nav h1{font-size:16px;margin:0 0 12px}
                nav h2{font-size:12px;text-transform:uppercase;color:#5d6480;margin:14px 0 6px}nav button{display:flex;gap:8px;width:100%%;text-align:left;border:0;
                background:none;padding:8px;border-radius:8px;cursor:pointer;font:inherit;color:inherit}nav button.on{background:#eef0ff;color:#4338ca}nav .done:before{content:"\\2713";color:#16a34a}
                nav .todo:before{content:"\\25CB";color:#9aa0b8}main{flex:1;padding:28px;max-width:900px}h2.t{margin-top:0}.text{white-space:pre-wrap;line-height:1.7}
                video,iframe{width:100%%;aspect-ratio:16/9;border:0;border-radius:12px;background:#000}.q{background:#fff;border:1px solid #e3e6ef;border-radius:12px;padding:14px;margin:12px 0}
                .q label{display:block;padding:6px;border-radius:6px;cursor:pointer}.q label.right{background:#dcfce7}.q label.wrong{background:#fee2e2}
                .btn{background:#5b4cf0;color:#fff;border:0;border-radius:10px;padding:10px 18px;font:inherit;cursor:pointer}.bar{height:8px;background:#e3e6ef;border-radius:9px;margin:8px 0 16px}
                .bar span{display:block;height:100%%;background:#5b4cf0;border-radius:9px}.foot{display:flex;justify-content:space-between;margin-top:24px}.res{font-weight:700;margin-top:10px}
                @media(max-width:760px){body{display:block}nav{width:auto;border-right:0;border-bottom:1px solid #e3e6ef}}
                </style></head><body><nav id="nav"></nav><main id="main"></main>
                <script src="course.js"></script>
                <script>
                (function(){
                  var api=null;function find(w){var n=0;while(w&&!w.API&&w.parent&&w.parent!==w&&n++<10)w=w.parent;return w&&w.API?w.API:null}
                  api=find(window)||(window.opener?find(window.opener):null);
                  function get(k){try{return api?api.LMSGetValue(k):''}catch(e){return ''}}function set(k,v){try{if(api)api.LMSSetValue(k,String(v))}catch(e){}}
                  function commit(){try{if(api)api.LMSCommit('')}catch(e){}}
                  if(api){try{api.LMSInitialize('')}catch(e){}}
                  var C=window.COURSE,list=[];C.sections.forEach(function(s,si){s.lessons.forEach(function(l){list.push({s:si,l:l})})});
                  var state={seen:{},scores:{}};try{var sd=get('cmi.suspend_data');if(sd)state=JSON.parse(sd)}catch(e){}
                  var at=Math.min(list.length-1,parseInt(get('cmi.core.lesson_location')||'0',10)||0);
                  if(get('cmi.core.lesson_status')==='not attempted')set('cmi.core.lesson_status','incomplete');
                  function save(){var quizzes=list.filter(function(x){return x.l.quiz});var total=0;quizzes.forEach(function(x){total+=state.scores[x.l.id]||0});
                    var score=quizzes.length?Math.round(total/quizzes.length):100;var allSeen=list.every(function(x){return state.seen[x.l.id]});
                    var passMark=quizzes.length?Math.max.apply(null,quizzes.map(function(x){return x.l.quiz.passMark||50})):0;
                    set('cmi.suspend_data',JSON.stringify(state));set('cmi.core.lesson_location',at);if(quizzes.length){set('cmi.core.score.min',0);set('cmi.core.score.max',100);set('cmi.core.score.raw',score)}
                    if(allSeen)set('cmi.core.lesson_status',quizzes.length?(score>=passMark?'passed':'failed'):'completed');commit();}
                  function esc(t){return String(t==null?'':t).replace(/[&<>"]/g,function(c){return{'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]})}
                  function nav(){var h='<h1>'+esc(C.title)+'</h1><div class="bar"><span style="width:'+Math.round(Object.keys(state.seen).length/list.length*100)+'%%"></span></div>';
                    C.sections.forEach(function(s,si){h+='<h2>'+esc(s.title)+'</h2>';list.forEach(function(x,i){if(x.s===si)h+='<button class="'+(i===at?'on ':'')+(state.seen[x.l.id]?'done':'todo')+'" data-i="'+i+'">'+esc(x.l.title)+'</button>'})});
                    var n=document.getElementById('nav');n.innerHTML=h;n.querySelectorAll('button').forEach(function(b){b.onclick=function(){go(+b.dataset.i)}})}
                  function show(){var x=list[at],l=x.l,h='<h2 class="t">'+esc(l.title)+'</h2>';
                    if(l.video)h+='<video controls src="'+esc(l.video)+'"></video>';else if(l.type==='VIDEO')h+='<p><em>This video is not included in the package.</em></p>';
                    if(l.url)h+='<iframe src="'+esc(l.url)+'" allowfullscreen></iframe>';
                    if(l.text&&!l.url)h+='<div class="text">'+esc(l.text)+'</div>';
                    if(l.quiz){h+='<form id="quiz">';l.quiz.questions.forEach(function(q,qi){h+='<div class="q"><strong>'+(qi+1)+'. '+esc(q.text)+'</strong>';
                      q.options.forEach(function(o,oi){h+='<label><input type="'+(q.multi?'checkbox':'radio')+'" name="q'+qi+'" value="'+oi+'"> '+esc(o.text)+'</label>'});h+='</div>'});
                      h+='<button class="btn" type="submit">Check my answers</button><div class="res" id="res"></div></form>';}
                    h+='<div class="foot"><button class="btn" id="prev">Previous</button><button class="btn" id="next">'+(at===list.length-1?'Finish':'Next')+'</button></div>';
                    var m=document.getElementById('main');m.innerHTML=h;
                    if(!l.quiz){state.seen[l.id]=true;save()}
                    document.getElementById('prev').disabled=at===0;document.getElementById('prev').onclick=function(){go(at-1)};
                    document.getElementById('next').onclick=function(){if(at<list.length-1)go(at+1);else{save();try{if(api)api.LMSFinish('')}catch(e){}m.innerHTML='<h2>Well done!</h2><p>You have finished '+esc(C.title)+'.</p>'}};
                    var f=document.getElementById('quiz');if(f)f.onsubmit=function(e){e.preventDefault();var got=0,max=0;l.quiz.questions.forEach(function(q,qi){var pts=q.points||1;max+=pts;
                      var picked=[].slice.call(f.querySelectorAll('[name=q'+qi+']')).map(function(inp,oi){var lab=inp.parentNode;lab.className=q.options[oi].correct?'right':(inp.checked?'wrong':'');return inp.checked===!!q.options[oi].correct});
                      if(picked.every(Boolean))got+=pts});var pct=max?Math.round(got/max*100):100;state.scores[l.id]=Math.max(state.scores[l.id]||0,pct);state.seen[l.id]=true;
                      document.getElementById('res').textContent='Score: '+pct+'%% ('+(pct>=(l.quiz.passMark||50)?'passed':'not passed yet')+')';save();nav()};
                    nav();window.scrollTo(0,0)}
                  function go(i){at=Math.max(0,Math.min(list.length-1,i));show()}
                  window.addEventListener('beforeunload',function(){save();try{if(api)api.LMSFinish('')}catch(e){}});
                  if(list.length)show();else document.getElementById('main').textContent='This course has no lessons yet.';
                })();
                </script></body></html>
                """.formatted(xml(title));
    }

    private static void put(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String ext(String key) {
        int dot = key.lastIndexOf('.');
        return dot < 0 ? ".mp4" : key.substring(dot);
    }

    private static String xml(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
