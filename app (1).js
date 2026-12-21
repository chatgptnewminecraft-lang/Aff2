const RANKS = {
 copper:{name:'Медный',index:'01 / 08',symbol:'Cu',exp:'+3%',tm:'+2%',description:'Стартовая ступень для тех, кто хочет быстрее развиваться и получать первые дополнительные возможности.',perks:['Одно дополнительное обновление ежедневного задания.','Небольшая ежедневная награда.','Скидка 2% на улучшение личного склада.','Сохранение двух наборов заданий.','Небольшой бонус за первое выполненное ежедневное задание.']},
 iron:{name:'Железный',index:'02 / 08',symbol:'Fe',exp:'+5%',tm:'+3%',description:'Больше ежедневной гибкости и дополнительный слот задания для регулярной игры.',perks:['Два обновления ежедневных заданий.','Одно дополнительное активное ежедневное задание.','Скидка 3% на улучшение склада.','Один бесплатный ремонт инструмента в день — после реализации полноценного ремонта.','Перенос одной ежедневной награды на следующий день.']},
 gold:{name:'Золотой',index:'03 / 08',symbol:'Au',exp:'+7%',tm:'+5%',description:'Для игроков, которые регулярно закрывают ежедневные и недельные цели.',perks:['Один дополнительный недельный контракт.','Скидка 5% на улучшение склада.','Дополнительные варианты ежедневных заданий.','Награда за серию активности в течение семи дней.','Возможность заменить одно недельное задание.']},
 diamond:{name:'Алмазный',index:'04 / 08',symbol:'Dia',exp:'+9%',tm:'+7%',description:'Ступень для тех, кто любит длинные цепочки шахтёрских испытаний.',perks:['Два дополнительных обновления заданий.','Скидка 7% на улучшение склада.','Бонус за цепочку шахтёрских задач.','Ещё один сохраняемый набор заданий.','Небольшой шанс получить дополнительный обычный ресурс при добыче.']},
 obsidian:{name:'Обсидиановый',index:'05 / 08',symbol:'Ob',exp:'+11%',tm:'+9%',description:'Улучшенные контракты и больше контроля над ежедневными наградами.',perks:['Один дополнительный недельный контракт.','Скидка 8% на улучшение склада.','Улучшенные награды за сложные шахтёрские задания.','Перенос до двух ежедневных наград.','Скидка на ремонт инструмента после реализации ремонта.']},
 crystal:{name:'Кристальный',index:'06 / 08',symbol:'Cr',exp:'+13%',tm:'+10%',description:'Расширенный набор активных заданий и бонусы за завершение недельных серий.',perks:['Два дополнительных активных ежедневных задания.','Три обновления ежедневных заданий.','Скидка 10% на улучшение склада.','Один дополнительный недельный контракт.','Бонус за выполнение всех недельных шахтёрских заданий.','Повышенная награда за завершение цепочки заданий.']},
 titan:{name:'Титановый',index:'07 / 08',symbol:'Ti',exp:'+16%',tm:'+12%',description:'Почти вершина лестницы: особые контракты и усиленный недельный план.',perks:['Два дополнительных недельных задания.','Скидка 12% на улучшение склада.','Четыре обновления ежедневных заданий.','Доступ к специальным сложным контрактам.','Дополнительная награда за недельный план.','Один раз в неделю можно восстановить пропущенную серию ежедневной активности.']},
 terra:{name:'Легенда',index:'08 / 08',symbol:'TM',exp:'+25%',tm:'+20%',description:'Высшая проектная ступень. Все преимущества и бонусы требуют окончательного утверждения и реализации.',perks:['Планируемая скидка на улучшение склада.','Планируемые дополнительные награды за задания.','Планируемые дополнительные слоты заданий.','Планируемые недельные контракты.','Планируемые циклы наград.','Все эффекты будут опубликованы после утверждения баланса.']}
};
const modal=document.getElementById('rankModal');
const toast=document.getElementById('toast');
function openRank(id){
 const r=RANKS[id]; if(!r)return;
 document.getElementById('modalIndex').textContent=`RANK DETAILS · ${r.index}`;
 document.getElementById('modalEmblem').innerHTML=`<span>${r.symbol}</span>`;
 document.getElementById('modalTitle').textContent=r.name;
 document.getElementById('modalDescription').textContent=r.description;
 document.getElementById('modalStats').innerHTML=`<div><b>${r.exp}</b><small>БОНУС EXP</small></div><div><b>${r.tm}</b><small>БОНУС TM</small></div>`;
 document.getElementById('modalPerks').innerHTML=r.perks.map(x=>`<li>${x}</li>`).join('');
 modal.hidden=false; document.body.style.overflow='hidden'; document.getElementById('modalClose').focus();
}
function closeRank(){modal.hidden=true;document.body.style.overflow='';}
document.querySelectorAll('[data-open]').forEach(btn=>btn.addEventListener('click',()=>openRank(btn.dataset.open)));
document.getElementById('modalClose').addEventListener('click',closeRank);
document.getElementById('modalCta').addEventListener('click',closeRank);
modal.addEventListener('click',e=>{if(e.target===modal)closeRank()});
document.addEventListener('keydown',e=>{if(e.key==='Escape'&&!modal.hidden)closeRank()});
document.querySelectorAll('[data-filter]').forEach(btn=>btn.addEventListener('click',()=>{
 document.querySelectorAll('[data-filter]').forEach(b=>b.classList.remove('active'));
 btn.classList.add('active'); const f=btn.dataset.filter; let count=0;
 document.querySelectorAll('.rank-card').forEach(card=>{const show=f==='all'||(f==='top'?card.dataset.group==='top':card.dataset.group===f);card.hidden=!show;if(show)count++;});
 document.getElementById('rankCount').textContent=String(count).padStart(2,'0');
}));
const mobileMenu=document.getElementById('mobileMenu');
mobileMenu.addEventListener('click',()=>{const nav=document.querySelector('.desktop-nav');const open=nav.classList.toggle('open');mobileMenu.setAttribute('aria-expanded',String(open));mobileMenu.textContent=open?'×':'☰';});
document.querySelectorAll('.desktop-nav a').forEach(a=>a.addEventListener('click',()=>{document.querySelector('.desktop-nav').classList.remove('open');mobileMenu.setAttribute('aria-expanded','false');mobileMenu.textContent='☰';}));
document.getElementById('year').textContent=new Date().getFullYear();
