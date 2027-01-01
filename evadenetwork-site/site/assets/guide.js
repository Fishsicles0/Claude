/* HCF guide: the DTR calculator, the section bar, and "times are in your time zone". */
(()=>{
const $=(s,r=document)=>r.querySelector(s), $$=(s,r=document)=>[...r.querySelectorAll(s)];

/* patch log: a link to an older update opens it */
const openUp=()=>{const u=location.hash.length>1&&document.getElementById(location.hash.slice(1)),d=u&&$('.up-m',u);if(d&&!d.open){d.open=true;u.scrollIntoView()}};
if($('.up-m')){openUp();addEventListener('hashchange',openUp)}

const tz=$('[data-tz]');
if(tz&&document.documentElement.classList.contains('has-times'))tz.textContent='These events start by themselves. Times are in your time zone.';

const c=$('[data-calc]');
if(c){
  const MAX=[5,4,6,8,10];           // DTR for a team of 1 to 5 (server config: solo 5, then 2 per member)
  let team=5,dead=0;
  const seg=$$('.calc-seg button',c),pips=$('[data-pips]',c),out=$('[data-out]',c),num=$('[data-deaths]',c),[less,more]=$$('.calc-step button',c);
  const draw=()=>{const max=MAX[team-1];dead=Math.min(dead,max);const left=max-dead;
    seg.forEach((b,i)=>b.setAttribute('aria-pressed',String(i+1===team)));num.textContent=dead;less.disabled=!dead;more.disabled=!left;
    pips.textContent='';for(let i=0;i<max;i++){const p=document.createElement('i');if(i>=left)p.className='gone';pips.append(p)}
    c.classList.toggle('raid',!left);
    const b=document.createElement('b');b.textContent=left?left+' DTR.':'0 DTR. Raidable.';
    out.replaceChildren(b,left?` Your base is safe. ${left} more death${left>1?'s':''} and it can be raided.`:' Enemies can break in and open your chests.')};
  seg.forEach((b,i)=>b.addEventListener('click',()=>{team=i+1;draw()}));
  [less,more].forEach(b=>b.addEventListener('click',()=>{dead+=+b.dataset.d;draw()}));
  draw();
}

// Phones: tables of more than 8 rows start short (guide.css). Without this script every row shows.
$$('.g-tbl').forEach(t=>{const rows=$$('tbody tr',t);if(rows.length<9)return;
  const b=document.createElement('button'),s=document.createElement('span');b.type='button';b.className='g-more';
  s.textContent='Show all '+rows.length;b.append(s);b.setAttribute('aria-label','Show all '+rows.length+': '+(t.caption?t.caption.textContent.replace(/^All \d+ /,''):'rows'));
  t.classList.add('cut');t.after(b);
  b.addEventListener('click',()=>{t.classList.remove('cut');b.remove();const h=$('th',rows[5]);h.tabIndex=-1;h.focus({preventScroll:true})})});

const links=$$('.g-nav a[href^="#"]'),bar=$('.g-nav .wrap');
if(bar){const n=bar.parentElement,f=()=>{n.classList.toggle('more-l',bar.scrollLeft>8);n.classList.toggle('more-r',bar.scrollLeft+bar.clientWidth<bar.scrollWidth-8)};
  f();bar.addEventListener('scroll',f,{passive:true});addEventListener('resize',f);document.fonts&&document.fonts.ready.then(f)}
if(links.length&&'IntersectionObserver' in window){
  const io=new IntersectionObserver(es=>es.forEach(e=>{if(!e.isIntersecting)return;
    links.forEach(a=>{const on=a.getAttribute('href')==='#'+e.target.id;on?a.setAttribute('aria-current','true'):a.removeAttribute('aria-current');
      if(on&&bar.scrollWidth>bar.clientWidth)bar.scrollLeft=a.offsetLeft-(bar.clientWidth-a.offsetWidth)/2})}),{rootMargin:'-30% 0px -65% 0px'});
  links.forEach(a=>{const s=$(a.getAttribute('href'));s&&io.observe(s)});
}
})();
