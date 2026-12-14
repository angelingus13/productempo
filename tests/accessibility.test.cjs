const { chromium } = require("playwright");
const path = require("node:path");
const assert = require("node:assert/strict");
(async () => {
  const browser = await chromium.launch({
    headless: true,
    executablePath: process.env.PLAYWRIGHT_EXECUTABLE_PATH || undefined,
  });
  const page = await browser.newPage({ viewport: { width: 412, height: 915 } });
  const errors = [];
  page.on("pageerror", (e) => errors.push(e.message));
  await page.addInitScript(() => {
    let data = {
      version: 3,
      topics: [],
      history: [],
      categories: [],
      items: [],
      meta: {},
    };
    let plusPreview=false;
    window.testSnapshot = () => JSON.parse(JSON.stringify(data));
    window.Native = {
      call(a, raw) {
        const p = JSON.parse(raw);
        if(a === "saveTopicEditor") {
          const old=data.topics.find(t=>t.id===p.item.id)||null;
          if(JSON.stringify(old)!==JSON.stringify(p.expected))return JSON.stringify({error:"El original cambió o ya no existe. Tu borrador sigue aquí."});
          const t={...p.item,id:p.item.id||Date.now(),completedCount:old?.completedCount||0};
          data.topics=data.topics.filter(x=>x.id!==t.id);data.topics.push(t);
          return JSON.stringify(t);
        }

        if(a === "editorDrafts") {
          const drafts=JSON.parse(localStorage.getItem("testEditorDrafts")||"{}");
          if(p.operation==="write")drafts[p.id]=p.draft;
          if(p.operation==="clear")delete drafts[p.id];
          localStorage.setItem("testEditorDrafts",JSON.stringify(drafts));
          return JSON.stringify({drafts});
        }
        if(a === "saveEditor") {
          const old=data.items.find(x=>x.id===p.item.id)||null;
          if(JSON.stringify(old)!==JSON.stringify(p.expected))return JSON.stringify({error:"El original cambió o ya no existe. Tu borrador sigue aquí."});
          data.items=data.items.filter(x=>x.id!==p.item.id);data.items.push(p.item);
          return JSON.stringify(p.item);
        }

        if (a === "quickDraft") {
          if(p.operation === "write") localStorage.setItem("testQuickDraft",JSON.stringify({id:p.id,title:p.title,when:p.when}));
          if(p.operation === "clear") localStorage.removeItem("testQuickDraft");
          return localStorage.getItem("testQuickDraft") || "{}";
        }
        if (a === "load") return JSON.stringify(data);
        if (a === "plusStatus") return JSON.stringify({active:plusPreview,preview:plusPreview,debug:true,configured:false,canBuy:false,message:"Compras sin configurar"});
        if (a === "plusPreview") plusPreview=p.on;
        if (["plusPlan","plusApply","plusTemplate","plusReport"].includes(a)&&!plusPreview)return JSON.stringify({error:"Plus requerido"});
        if(a==="plusReport")return JSON.stringify({start:"2026-09-08",end:"2026-09-21",current:50,previous:25,sessions:2,days:[{date:"2026-09-20",value:25},{date:"2026-09-21",value:25}]});
        if(a==="plusPlan")return JSON.stringify({blocks:p.tasks.map((t,i)=>({id:"block"+i,kind:"event",title:data.items.find(x=>x.id===t.id).title,date:p.date,start:"10:00",end:"10:25",repeat:"none",reminder:-1})),unplaced:[]});
        if(a==="plusApply"){data.items.push(...p.preview);return JSON.stringify({count:p.preview.length});}
        if(a==="plusTemplate"){let t=data.items.find(x=>x.id===p.id);data.items.push(...t.steps.map((title,i)=>({id:"batch-"+p.token+"-"+i,kind:"task",title,date:p.date,priority:2,subtasks:[]})));return JSON.stringify({count:t.steps.length});}

        if (a === "save") {
          data.items = data.items.filter((x) => x.id !== p.id);
          data.items.push(p);
        }
        if (a === "meta") data.meta[p.key] = p.value;
        // Native business rules are exercised by Robolectric; this adapter drives UI state.
        if (a === "taskComplete") {
          const task = data.items.find(x => x.id === p.id);
          task.done = p.done;
          task.completed = p.done ? Date.now() : 0;
        }
        if (a === "timerCommand") {
          const timer = data.meta.timer ||= { phase: "work", duration: 25, remaining: 1500000, count: 0, running: false };
          if (p.command === "start") { timer.running = true; timer.end = Date.now() + timer.remaining; }
          if (p.command === "pause") { timer.remaining = Math.max(0, timer.end - Date.now()); timer.running = false; }
          if (p.command === "reset") { timer.running = false; timer.remaining = timer.duration * 60000; }
        }
        if (a === "delete")
          data.items = data.items.filter((x) => x.id !== p.id);
        if (a === "saveTopic") {
          data.topics = data.topics.filter((x) => x.id !== p.id);
          data.topics.push({
            ...p,
            id: p.id || Date.now(),
            completedCount: p.completedCount || 0,
          });
        }
        if (a === "deleteTopic")
          data.topics = data.topics.filter((x) => x.id !== p.id);
        if (a === "review") {
          let t = data.topics.find((t) => t.id === p.id);
          t.nextDue = "2099-01-01";
          t.completedCount++;
          data.history.push({ topicId: t.id, completedAt: Date.now() });
        }
        return '{"ok":true}';
      },
    };
  });
  const { pathToFileURL } = require("node:url");
  await page.goto(pathToFileURL(path.resolve(__dirname, "../app/src/main/assets/index.html")).href);

  const fs=require("node:fs");
  await page.evaluate(fs.readFileSync(process.env.AXE_PATH,"utf8"));

  await page.emulateMedia({reducedMotion:"reduce"});
  const results=[];
  for(const dark of [false,true]){
    await page.evaluate(dark=>document.body.classList.toggle("dark",dark),dark);
    for(const scale of [1,2]){
      await page.setViewportSize({width:360,height:800});
      await page.evaluate(scale=>document.documentElement.style.fontSize=(16*scale)+"px",scale);
      for(const destination of ["home","tasks","agenda","pomo","habits","reviews","settings","search"]){
        await page.evaluate(p=>setPage(p),destination);
        const r=await page.evaluate(()=>axe.run(document,{runOnly:{type:"tag",values:["wcag2a","wcag2aa","wcag21aa"]}}));
        const overflow=await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth+1);
        const overflowing = overflow ? await page.evaluate(()=>[...document.querySelectorAll("body *")].filter(e=>e.getBoundingClientRect().right>innerWidth+1 || (e.clientWidth>0 && e.scrollWidth>e.clientWidth+1)).map(e=>({tag:e.tagName,cls:e.className,width:e.clientWidth,scroll:e.scrollWidth,text:e.textContent.slice(0,70)}))) : [];
        results.push({dark,scale,page:destination,overflow,overflowing,violations:r.violations.map(v=>({id:v.id,nodes:v.nodes.map(n=>({target:n.target,summary:n.failureSummary}))}))});
      }
    }
  }
  await page.evaluate(()=>quickCapture());
  const formReport=await page.evaluate(()=>axe.run(document,{runOnly:{type:"tag",values:["wcag2a","wcag2aa","wcag21aa"]}}));
  results.push({page:"quickCapture",violations:formReport.violations});
  await page.screenshot({path:path.resolve(__dirname,"../screenshots/20-texto-grande.png")});
  console.log(JSON.stringify(results,null,2));
  await browser.close();
  assert(results.every(r=>!r.overflow&&!r.violations.length),"Accessibility or layout failures; inspect report");
})().catch(e=>{console.error(e);process.exit(1)});
