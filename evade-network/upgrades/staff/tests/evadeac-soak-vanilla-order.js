// Make a mineflayer bot send sprint changes the way the game does: with the movement packet, after that tick's hit.
module.exports=function(b){ const w=b._client.write.bind(b._client); const q=[];
  b._client.write=(name,data)=>{
    if(name==='entity_action'&&data&&/sprinting/.test(data.actionId)){ q.push([name,data]); return; }
    if(/^(position|position_look|look|flying|tick_end)$/.test(name)) while(q.length){ const [n,d]=q.shift(); w(n,d); }
    return w(name,data); }; };
