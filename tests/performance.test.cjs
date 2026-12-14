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
    let trash=[];
    window.testSeed = items => {data.items = items;};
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
        if(a === "trashList") return JSON.stringify({items:trash});
        if(a === "trashRestore") {const entry=trash.find(x=>x.item.id===p.id);if(entry.item.kind==="topic"){data.topics.push(entry.item.topic);data.history.push(...entry.item.history);}else data.items.push(entry.item);trash=trash.filter(x=>x.item.id!==p.id);}
        if(a === "trashPurge") trash=trash.filter(x=>x.item.id!==p.id);
        if(a === "delete") {const item=data.items.find(x=>x.id===p.id);if(item&&["task","habit","event"].includes(item.kind))trash.push({item,deletedAt:Date.now()});}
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
        if (a === "deleteTopic") {
          const topic=data.topics.find(x=>x.id===p.id);
          if(topic)trash.push({item:{id:"topic:"+p.id,kind:"topic",title:topic.title,topic,history:data.history.filter(h=>h.topicId===p.id)},deletedAt:Date.now()});
          data.topics=data.topics.filter(x=>x.id!==p.id);data.history=data.history.filter(h=>h.topicId!==p.id);
        }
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

  const result=await page.evaluate(()=>{
    state.items=Array.from({length:5000},(_,i)=>({id:"load-"+i,kind:"task",title:"Tarea "+i,priority:2,date:"",project:"",notes:"",tags:"",subtasks:[],done:false}));
    const started=performance.now(); setPage("tasks");
    const first=performance.now()-started;
    const initiallyVisible=document.querySelectorAll(".item-main").length;
    query="Tarea 4999";const searched=performance.now();render();
    return {records:5000,initiallyVisible,initialMs:Math.round(first),searchMs:Math.round(performance.now()-searched),visible:document.querySelectorAll(".item-main").length};
  });
  assert.equal(result.initiallyVisible,50);
  assert.equal(result.visible,1);
  assert.equal(await page.locator(".item-title").textContent(),"Tarea 4999");
  await page.evaluate(()=>{
    testSeed(Array.from({length:123},(_,i)=>({id:"page-"+i,kind:"task",title:"Página "+i,priority:(i%3)+1,date:i%2?today():"",project:"",subtasks:[],done:false})));
    state=call("load");query="";taskFilter="open";render();
  });
  const seen=[];
  for(let i=0;i<3;i++){
    seen.push(...await page.locator(".item-title").allTextContents());
    if(i<2)await page.getByRole("button",{name:"Página siguiente",exact:true}).click();
  }
  assert.equal(seen.length,123);assert.equal(new Set(seen).size,123);
  await page.getByLabel("Buscar tareas",{exact:true}).fill("Página 122");
  await page.getByLabel("Buscar tareas",{exact:true}).press("Enter");
  assert.equal(await page.locator(".item-title").textContent(),"Página 122");
  assert.equal(await page.locator(".list-pagination").count(),0);
  await page.evaluate(()=>{
    testSeed(Array.from({length:101},(_,i)=>({id:"last-"+i,kind:"task",title:"Última "+i,priority:2,date:"",project:"",subtasks:[],done:false})));
    state=call("load");query="";taskFilter="open";render();taskPage=2;render();
    completeTask(rows("task").find(t=>t.id==="last-100"));
  });
  assert.equal(await page.locator(".item-main").count(),50);
  await page.getByText("51–100 de 100 tareas · Página 2 de 2",{exact:true}).waitFor();
  assert.equal(await page.getByRole("button",{name:"Página siguiente",exact:true}).count(),0);
  await page.setViewportSize({width:360,height:800});
  await page.evaluate(()=>document.documentElement.style.fontSize="32px");
  assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1));
  await page.screenshot({path:path.resolve(__dirname,"../screenshots/21-tareas-paginadas.png")});
  console.log(JSON.stringify(result));
  console.log("PASS: bounded task rendering, full-collection search, no missing/duplicate tasks across pages, reset after search, clamp after completion, 200% layout.");
  await browser.close();
})().catch(e=>{console.error(e);process.exit(1)});
