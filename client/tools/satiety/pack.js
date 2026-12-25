const fs=require('fs');
const out=process.argv[2]||'../../src/pet';
const idle=fs.readFileSync(out+'/idle.webp');
const header=idle.subarray(0,idle.indexOf("ANMF"));
function frame(mode,i) {
 const data=fs.readFileSync('frames/'+mode+'-'+String(i).padStart(3,'0')+'.webp');
 const rgb=data.subarray(data.toString('ascii',12,16)==='VP8X'?30:12);
 const tag=Buffer.alloc(24);
 tag.write('ANMF');tag.writeUInt32LE(16+rgb.length,4);tag.writeUIntLE(529,14,3);tag.writeUIntLE(447,17,3);tag.writeUIntLE(25,20,3);tag[23]=2;
 return Buffer.concat([tag,rgb])
}
for(const [mode,count,name] of process.argv.includes('--season')?[[4,200,'season']]:process.argv.includes('--poison')?[[3,200,'poison']]:[[0,240,'stuffed'],[1,160,'full'],[2,140,'refuse']]){
 let frames=Array.from({length:count},(_,i)=>frame(mode,i))
 if(mode===4){
  // Reuse the original compressed idle frames so the breathing loop crosses
  // the clip boundary without a change of texture or another lossy encode.
  let pos=idle.indexOf("ANMF")
  for(let i=0;i<168;i++){
   const len=idle.readUInt32LE(pos+4)
   if(i===0||i>=149)frames[i===0?0:i+32]=idle.subarray(pos,pos+8+len+(len%2))
   pos+=8+len+(len%2)
  }
  if(pos!==idle.length)throw Error('Unexpected idle frame count')
 }
 if(mode===0||mode===2)frames[count-1]=frame(1,0)
 const file=Buffer.concat([header,...frames]);file.writeUInt32LE(file.length-8,4);
 if(mode!==1)file.writeUInt16LE(1,file.indexOf("ANIM")+12);
 fs.writeFileSync(out+'/'+name+'.webp',file)
 console.log(name,count,file.length)
}
