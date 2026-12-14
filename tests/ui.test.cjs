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
    window.testLoadCount=0;
    window.testDriveOpens=0;
    let plusPreview=false;
    let trash=[];
    window.testSnapshot = () => JSON.parse(JSON.stringify(data));
    window.Native = {
      call(a, raw) {
        if(a === "driveOpen"){window.testDriveOpens++;return "{}";}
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
        if (a === "load") {window.testLoadCount++;return JSON.stringify(data);}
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
  const nav = (name) =>
    page.locator("#nav").getByRole("button", { name, exact: true }).click();
  const planTool = async (name) => { const target=page.getByRole("button",{name,exact:true}); if(!await target.isVisible())await page.getByText("Organizar mi plan",{exact:true}).click(); await target.click(); };
  const submit = () => page.locator("#submit-form").click();
  assert.equal(await page.locator("#nav button").count(), 5);
  await nav("Plan");
  await page
    .getByRole("button", { name: "Opciones de tareas", exact: true })
    .click();
  await page.getByRole("button", { name: /Proyectos y listas/ }).click();
  await page
    .getByRole("button", { name: "+ Crear proyecto", exact: true })
    .click();
  await page.getByLabel("Nombre", { exact: true }).fill("Estudio");
  await submit();
  await page.getByRole("button", { name: "+ Nueva", exact: true }).click();
  await page.getByLabel("¿Qué quieres hacer?").fill("Aprender con calma");
  await page
    .getByLabel("Proyecto", { exact: true })
    .selectOption({ label: "Estudio" });
  await page.getByText("Notas, etiquetas y subtareas", { exact: true }).click();
  await page.getByLabel("Una subtarea por línea").fill("Leer\nPracticar");
  await page
    .getByLabel("Notas", { exact: true })
    .fill("Nota de prueba <script>alert(1)</script>");
  await submit();
  await page
    .getByRole("button", { name: /Aprender con calma.*Estudio/ })
    .click();
  await page
    .getByRole("button", { name: "Subtarea Leer", exact: true })
    .click();
  assert.equal(
    await page.evaluate(
      () =>
        testSnapshot().items.find((x) => x.kind === "task").subtasks[0].done,
    ),
    true,
  );
  await page
    .getByRole("button", { name: "Marcar como hecha", exact: true })
    .click();
  await page.getByRole("button", { name: "Hechas", exact: true }).click();
  await page
    .getByRole("button", { name: "Reabrir Aprender con calma", exact: true })
    .click();
  await nav("Hábitos");
  await page.getByRole("button", { name: "+ Nuevo", exact: true }).click();
  await page.getByLabel("¿Qué hábito quieres cuidar?").fill("Menos pantallas");
  await page.getByLabel("Quiero…").selectOption("true");
  await page.getByLabel("Meta o límite diario").fill("0");
  await submit();
  await page
    .getByRole("button", { name: "Registrar Menos pantallas", exact: true })
    .click();
  await submit();
  assert.equal(
    await page.evaluate(
      () => testSnapshot().items.find((x) => x.kind === "log").value,
    ),
    0,
  );
  await page.getByRole("button", { name: /Menos pantallas.*reducir/ }).click();
  assert.equal(await page.locator(".heatmap button").count(), 28);
  await page.evaluate(() => handleBack());
  assert.equal(await page.locator("#sheet").evaluate((x) => x.open), false);
  await nav("Plan");
  await page.getByRole("button", { name: "Agenda", exact: true }).click();
  await page.getByRole("button", { name: "+ Bloque", exact: true }).click();
  await page
    .getByLabel("¿Para qué quieres reservar tiempo?")
    .fill("Tiempo para aprender");
  await page
    .getByText("Organizar, enlazar y añadir notas", { exact: true })
    .click();
  await page
    .getByLabel("Vincular con")
    .selectOption({ label: "Tarea · Aprender con calma" });
  await submit();
  await page.getByRole("button", { name: "Mes", exact: true }).click();
  assert.equal(await page.locator(".calendar button").count(), 42);
  await page.getByRole("button", { name: "Semana", exact: true }).click();
  await page
    .getByRole("button", { name: /Tiempo para aprender.*Personal/ })
    .click();
  await page.getByRole("button", { name: /Abrir elemento vinculado/ }).click();
  assert.match(
    await page.locator("#sheet-title").textContent(),
    /Aprender con calma/,
  );
  await page.evaluate(() => handleBack());
  await nav("Aprender");
  await page.getByRole("button", { name: "+ Tema", exact: true }).click();
  await page
    .getByLabel("¿Qué estás aprendiendo?")
    .fill("Cómo funciona la memoria");
  await page
    .getByLabel("Tus notas o respuesta")
    .fill("Recuperar la información fortalece el recuerdo.");
  await submit();
  await page
    .getByRole("button", { name: "Comenzar repaso", exact: true })
    .click();
  assert.equal(
    await page
      .getByText("Recuperar la información fortalece el recuerdo.", {
        exact: true,
      })
      .count(),
    0,
  );
  await page
    .getByRole("button", { name: "Mostrar mis notas", exact: true })
    .click();
  await page.getByRole("button", { name: "Lo recuerdo", exact: true }).click();
  assert.equal(
    await page
      .getByText("repaso completado en esta sesión", { exact: true })
      .count(),
    1,
  );
  await page
    .getByRole("button", { name: "Volver a mis temas", exact: true })
    .click();
  await nav("Enfoque");
  await page.getByRole("button", { name: "Comenzar", exact: true }).click();
  await page.getByRole("button", { name: "Pausar", exact: true }).click();
  await page.getByRole("button", { name: "Modo focus", exact: true }).click();
  assert.equal(await page.locator("body.focus").count(), 1);
  await page.evaluate(() => handleBack());
  assert.equal(await page.locator("body.focus").count(), 0);
  await page.getByRole("button", { name: "Mi progreso", exact: true }).click();
  await page.getByRole("button", { name: "Mi sesión", exact: true }).click();
  await page.getByRole("button", { name: "Ajustes", exact: true }).click();
  await page.getByRole("button", {name: /Tus dispositivos/}).click();
  assert.equal(await page.evaluate(()=>window.testDriveOpens),1);
  await page.screenshot({path:path.resolve(__dirname,"../screenshots/26-ajustes-drive.png")});
  await page.getByRole("button", { name: /Apariencia/ }).click();
  assert.equal(await page.locator("body.dark").count(), 1);
  await page.getByRole("button", { name: /Apariencia/ }).click();
  for (const width of [320, 360, 412, 768, 1024]) {
    await page.setViewportSize({ width, height: 915 });
    for (const name of ["Hoy", "Plan", "Enfoque", "Hábitos", "Aprender"]) {
      await nav(name);
      assert(
        await page.evaluate(
          () => document.documentElement.scrollWidth <= innerWidth + 1,
        ),
        `Overflow: ${width} ${name}`,
      );
      const boxes = await page.locator("#nav button").evaluateAll((nodes) =>
        nodes.map((x) => {
          const r = x.getBoundingClientRect();
          return {
            left: r.left,
            right: r.right,
            width: r.width,
            height: r.height,
          };
        }),
      );
      assert(
        boxes.every((b) => b.left >= 0 && b.right <= width && b.height >= 44),
        `Nav tap target: ${width} ${name}`,
      );
    }
  }
  await page.setViewportSize({ width: 320, height: 640 });
  await nav("Plan");
  await page.getByRole("button", { name: "Tareas", exact: true }).click();
  await page.getByRole("button", { name: "+ Nueva", exact: true }).click();
  await page.getByLabel("¿Qué quieres hacer?").fill("x".repeat(180));
  await submit();
  assert(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth + 1,
    ),
  );
  await page.getByRole("button", { name: "+ Nueva", exact: true }).click();
  await page.getByLabel("¿Qué quieres hacer?").fill("Borrador conservado");
  await page.evaluate(() => refresh());
  assert.equal(
    await page.getByLabel("¿Qué quieres hacer?").inputValue(),
    "Borrador conservado",
  );
  await page.evaluate(() => handleBack());
  await page.getByRole("button",{name:"Descartar cambios",exact:true}).click();
  await nav("Hoy");
  await page.getByRole("button", {name:"Elegir", exact:true}).click();
  await page.getByRole("checkbox",{name:"Aprender con calma",exact:true}).check();
  await submit();
  assert.equal(await page.locator(".priority-list .item").count(),1);
  await nav("Plan");
  await planTool("Mi semana");
  await page.getByRole("button",{name:"Añadir objetivo",exact:true}).click();
  await page.getByLabel("¿Qué quieres conseguir?").fill("Terminar el tema <script>no</script>");
  await submit();
  await page.getByRole("button",{name:"Completar objetivo Terminar el tema <script>no</script>",exact:true}).click();
  assert.equal(await page.evaluate(()=>testSnapshot().items.find(p=>p.kind==="plan"&&p.scope==="week").goals[0].done),true);
  await page.getByRole("button",{name:"Cerrar detalle",exact:true}).click();
  await planTool("Cierre del día");
  await page.getByRole("button",{name:"Escribir mi cierre",exact:true}).click();
  await page.getByLabel("¿Qué salió bien?").fill("He terminado una parte importante.");
  await submit();
  await page.getByText("He terminado una parte importante.",{exact:true}).waitFor();
  await page.evaluate(()=>refresh());
  assert.equal(await page.evaluate(()=>testSnapshot().items.find(p=>p.kind==="plan"&&p.scope==="day").priorities.length),1);
  await page.getByRole("button",{name:"Cerrar detalle",exact:true}).click();
  await nav("Hábitos");
  await page.getByRole("button",{name:"Gráficas de hábitos",exact:true}).click();
  await page.getByRole("heading",{name:"Hábitos cumplidos por día",exact:true}).waitFor();
  for(const width of [320,412,768]) {
    await page.setViewportSize({width,height:915});
    assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),"Charts overflow");
  }
  await page.locator("#habit-chart-filter").selectOption({label:"Menos pantallas"});
  assert.equal(await page.locator(".habit-donut strong").textContent(),"100%");
  await page.getByText("Ver y corregir registros",{exact:true}).click();
  const current=await page.evaluate(()=>today());
  await page.getByRole("button",{name:"Registros del "+current,exact:true}).click();
  await page.getByRole("button",{name:/Menos pantallas/}).click();
  await page.getByLabel("Cantidad realizada (0 también cuenta)").fill("1");
  await submit();
  assert.equal(await page.locator(".habit-donut strong").textContent(),"0%");
  await page.getByRole("button",{name:"Mes anterior",exact:true}).click();
  assert.equal(await page.locator(".habit-donut strong").textContent(),"—");
  await nav("Plan");
  await planTool("Herramientas Plus");
  assert.equal(await page.getByRole("button",{name:/Activar Plus/}).count(),0);
  await page.getByRole("button",{name:/Planificar mis tareas/}).click();
  await page.getByRole("heading",{name:"Productempo Plus",exact:true}).waitFor();
  await page.getByRole("button",{name:"Probar Plus sin pagar",exact:true}).click();
  await page.getByRole("button",{name:/Mis plantillas/}).click();
  await page.getByRole("button",{name:"Crear plantilla",exact:true}).click();
  await page.getByLabel("Nombre de la plantilla").fill("Preparar examen");
  await page.getByLabel("Una tarea por línea").fill("Leer apuntes\nPracticar preguntas");
  await submit();
  await page.getByRole("button",{name:/Preparar examen/}).click();
  await page.getByRole("button",{name:"Crear tareas desde esta plantilla",exact:true}).click();
  await submit();
  assert(await page.evaluate(()=>testSnapshot().items.some(t=>t.kind==="task"&&t.title==="Practicar preguntas")));
  await planTool("Herramientas Plus");
  await page.getByRole("button",{name:/Planificar mis tareas/}).click();
  await page.getByRole("checkbox",{name:"Leer apuntes",exact:true}).check();
  await submit();
  await page.getByRole("button",{name:"Guardar bloques en mi agenda",exact:true}).click();
  assert(await page.evaluate(()=>testSnapshot().items.some(t=>t.kind==="event"&&t.title==="Leer apuntes")));
  await planTool("Herramientas Plus");
  await page.getByRole("button",{name:/Informe de enfoque/}).click();
  await page.getByRole("button",{name:"Guardar informe PDF",exact:true}).waitFor();
  await page.getByRole("button",{name:"Cerrar detalle",exact:true}).click();
  await planTool("Herramientas Plus");
  await page.getByRole("button",{name:"Desactivar vista previa",exact:true}).click();
  assert.equal(await page.evaluate(()=>Native.call("plusStatus","{}").includes('"active":false')),true);
  await page.getByRole("button",{name:"Cerrar detalle",exact:true}).click();
  await nav("Hábitos");
  await page.getByRole("button",{name:"Acciones rápidas",exact:true}).click();
  await page.getByRole("button",{name:/Anotar una tarea/}).click();
  await page.getByLabel("¿Qué no quieres olvidar?").fill("Revisión para el examen");
  await page.evaluate(()=>handleBack());
  await page.getByRole("button",{name:"Seguir editando",exact:true}).click();
  assert.equal(await page.getByLabel("¿Qué no quieres olvidar?").inputValue(),"Revisión para el examen");
  await submit();
  await page.getByRole("button",{name:"Acciones rápidas",exact:true}).click();
  await page.getByRole("button",{name:/Buscar en Productempo/}).click();
  await page.getByLabel("Buscar en toda la app").fill("revision examen");
  await page.getByLabel("Buscar en toda la app").press("Enter");
  await page.getByRole("button",{name:/Revisión para el examen/}).click();
  await page.getByRole("heading",{name:"Revisión para el examen",exact:true}).waitFor();
  await page.getByRole("button",{name:"Cerrar detalle",exact:true}).click();
  for(const width of [320,360,412,768]){await page.setViewportSize({width,height:915});assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth+1),"Global search overflow");}
  await page.getByRole("button",{name:"Acciones rápidas",exact:true}).click();
  await page.getByRole("button",{name:/Anotar una tarea/}).click();
  await page.getByLabel("¿Qué no quieres olvidar?").fill("No guardar");
  await page.getByRole("button",{name:"Cerrar formulario",exact:true}).click();
  await page.getByRole("button",{name:"Descartar cambios",exact:true}).click();
  assert.equal(await page.evaluate(()=>testSnapshot().items.some(t=>t.title==="No guardar")),false);
  await page.evaluate(()=>quickCapture());
  await page.getByLabel("¿Qué no quieres olvidar?").fill("Borrador que sobrevive");
  const draftId = await page.evaluate(()=>JSON.parse(Native.call("quickDraft","{}")).id);
  await page.reload();
  await page.getByRole("button",{name:"Acciones rápidas",exact:true}).click();
  await page.locator("#sheet").getByRole("button",{name:/Continuar mi borrador/}).click();
  assert.equal(await page.getByLabel("¿Qué no quieres olvidar?").inputValue(),"Borrador que sobrevive");
  await submit();
  assert(await page.evaluate(id=>testSnapshot().items.some(t=>t.id===id&&t.title==="Borrador que sobrevive"),draftId));
  assert.equal(await page.evaluate(()=>JSON.parse(Native.call("quickDraft","{}")).id),undefined);
  await page.evaluate(()=>quickCapture());
  await page.getByLabel("¿Qué no quieres olvidar?").fill("Descartar también del disco");
  await page.reload();
  await page.evaluate(()=>quickCapture());
  await page.getByRole("button",{name:"Cerrar formulario",exact:true}).click();
  await page.getByRole("button",{name:"Descartar cambios",exact:true}).click();
  await page.reload();
  assert.equal(await page.evaluate(()=>JSON.parse(Native.call("quickDraft","{}")).id),undefined);
  await page.evaluate(() => { const task={...fresh("task"),id:"focus-task",title:"Lectura concentrada",subtasks:[]}; save(task); taskDetail(task); });
  await page.getByRole("button", {name:"Enfocarme",exact:true}).click();
  assert.equal(await page.getByLabel("Tarea vinculada",{exact:true}).inputValue(),"focus-task");
  await submit();
  assert.equal(await page.evaluate(()=>testSnapshot().meta.timer.taskId),"focus-task");
  await page.evaluate(() => {save({id:"focus-session",kind:"session",taskId:"focus-task",minutes:25,date:today(),title:"Lectura concentrada"}); taskDetail(rows("task").find(t=>t.id==="focus-task"));});
  await page.locator("#sheet").getByText("25 min",{exact:true}).waitFor();
  await page.getByText("1 sesión completada.",{exact:false}).waitFor();
  await page.screenshot({path:path.resolve(__dirname,"../screenshots/19-tarea-enfoque.png")});
  await page.evaluate(()=>removeItem(rows("task").find(t=>t.id==="focus-task")));
  await submit();
  assert.equal(await page.evaluate(()=>rows("task").some(t=>t.id==="focus-task")),false);
  await page.getByRole("button",{name:"Ajustes",exact:true}).click();
  await page.getByRole("button",{name:/Papelera Recupera/}).click();
  await page.getByRole("button",{name:/Lectura concentrada/}).click();
  await page.getByRole("button",{name:"Recuperar",exact:true}).click();
  assert.equal(await page.evaluate(()=>rows("task").some(t=>t.id==="focus-task")),true);
  await page.getByRole("heading",{name:"La papelera está vacía",exact:true}).waitFor();
  await page.evaluate(()=>removeItem(rows("task").find(t=>t.id==="focus-task")));
  await submit();
  await page.evaluate(()=>trashSheet());
  await page.getByRole("button",{name:/Lectura concentrada/}).click();
  await page.getByRole("button",{name:/Eliminar definitivamente No podrás/}).click();
  await submit();
  await page.evaluate(()=>trashSheet());
  await page.getByRole("heading",{name:"La papelera está vacía",exact:true}).waitFor();
  await page.evaluate(()=>{call("saveTopic",{id:123,title:"Tema recuperable",category:"Ciencias",nextDue:today(),intervals:"1,3,7",completedCount:3});state=call("load");topicDetail(state.topics.find(t=>t.id===123));});
  await page.locator("#sheet").getByText("Más opciones",{exact:true}).click();
  await page.getByRole("button",{name:/Eliminar tema Se conservará/}).click();
  await submit();
  assert.equal(await page.evaluate(()=>state.topics.some(t=>t.id===123)),false);
  await page.evaluate(()=>trashSheet());
  await page.getByRole("button",{name:/Tema recuperable/}).click();
  await page.getByRole("button",{name:"Recuperar",exact:true}).click();
  assert.equal(await page.evaluate(()=>state.topics.find(t=>t.id===123).completedCount),3);
  await page.evaluate(()=>{
    const baseline={from:"",start:add(today(),-3),days:"0,1,2,3,4,5,6",target:1,unit:"páginas",negative:false};
    const current={...baseline,from:today(),target:10,unit:"capítulos"};
    const h={...fresh("habit"),...current,id:"historical-habit",title:"Lectura histórica",ruleHistory:[baseline,current]};
    save(h);logHabit(h,add(today(),-1));
  });
  assert.equal(await page.getByLabel("Progreso en páginas",{exact:true}).inputValue(),"1");
  await page.getByLabel("Día",{exact:true}).fill(await page.evaluate(()=>today()));
  await page.getByLabel("Día",{exact:true}).dispatchEvent("change");
  await page.getByLabel("Progreso en capítulos",{exact:true}).waitFor();
  const beforeClockChange = await page.evaluate(()=>window.testLoadCount);
  await page.evaluate(()=>{window.originalNow=Date.now;Date.now=()=>window.originalNow()+3600000;});
  await page.waitForFunction(count=>window.testLoadCount>count,beforeClockChange,{timeout:4000});
  await page.evaluate(()=>{Date.now=window.originalNow;});
  await page.getByLabel("Progreso en capítulos",{exact:true}).waitFor();
  assert.deepEqual(errors, []);
  await browser.close();
  console.log(
    "PASS: five-destination navigation; task/project/subtask/reopen; negative habit + zero log; calendar 3 views + links; guided review; timer/pause/focus; light/dark; 5 widths; long text; back and draft preservation. Native bridge mocked.",
  );
})().catch((e) => {
  console.error(e);
  process.exit(1);
});
