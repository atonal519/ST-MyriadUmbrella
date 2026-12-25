(() => {
 'use strict';
 const root=document.getElementById('bn-home-preview'), get=id=>document.getElementById(id);
 const pending=new Map();let nextId=0,state={},currentView='home',editDirty=false;
 const names={ink:'墨伞',stone:'白鳥',moss:'青伞',bluebird:'蓝翼',redbird:'剪纸'};
 let updateActionBusy=false,updateOperation='',updateNotice=false,homeStatusStarted=false;
 let statusRequest=null;
 let themeList={open:false,ready:false,options:[]},themeRead=0;
 const reducedMotion=window.matchMedia('(prefers-reduced-motion: reduce)');
 const systemTheme=window.matchMedia('(prefers-color-scheme: dark)');
 function applyHomeTheme(){
  const dark=typeof state.dark==='boolean'?state.dark:systemTheme.matches;
  root.dataset.theme=dark?'dark':'light';
  document.documentElement.style.colorScheme=root.dataset.theme;
 }
 applyHomeTheme();
 systemTheme.addEventListener('change',applyHomeTheme);
 /* Heading and action SVGs: Lucide, https://github.com/lucide-icons/lucide/tree/main/icons
    Umbrella presets use the same official Lucide geometry; the approved dove preset is a local PNG.
ISC License

Copyright (c) 2026 Lucide Icons and Contributors

Permission to use, copy, modify, and/or distribute this software for any
purpose with or without fee is hereby granted, provided that the above
copyright notice and this permission notice appear in all copies.

THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES
WITH REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF
MERCHANTABILITY AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR
ANY SPECIAL, DIRECT, INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES
WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN
ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF
OR IN CONNECTION WITH THE USE OR PERFORMANCE OF THIS SOFTWARE.

---

The following Lucide icons are derived from the Feather project:

airplay, alert-circle, alert-octagon, alert-triangle, aperture, arrow-down-circle, arrow-down-left, arrow-down-right, arrow-down, arrow-left-circle, arrow-left, arrow-right-circle, arrow-right, arrow-up-circle, arrow-up-left, arrow-up-right, arrow-up, at-sign, calendar, cast, check, chevron-down, chevron-left, chevron-right, chevron-up, chevrons-down, chevrons-left, chevrons-right, chevrons-up, circle, clipboard, clock, code, columns, command, compass, corner-down-left, corner-down-right, corner-left-down, corner-left-up, corner-right-down, corner-right-up, corner-up-left, corner-up-right, crosshair, database, divide-circle, divide-square, dollar-sign, download, external-link, feather, frown, hash, headphones, help-circle, info, italic, key, layout, life-buoy, link-2, link, loader, lock, log-in, log-out, maximize, meh, minimize, minimize-2, minus-circle, minus-square, minus, monitor, moon, more-horizontal, more-vertical, move, music, navigation-2, navigation, octagon, pause-circle, percent, plus-circle, plus-square, plus, power, radio, rss, search, server, share, shopping-bag, sidebar, smartphone, smile, square, table-2, tablet, target, terminal, trash-2, trash, triangle, tv, type, upload, x-circle, x-octagon, x-square, x, zoom-in, zoom-out

The MIT License (MIT) (for the icons listed above)

Copyright (c) 2013-present Cole Bemis

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

 */
 const iconNodes={
  "umbrella": "<path d=\"M12 13v7a2 2 0 0 0 4 0\" /><path d=\"M12 2v2\" /><path d=\"M20.992 13a1 1 0 0 0 .97-1.274 10.284 10.284 0 0 0-19.923 0A1 1 0 0 0 3 13z\" />",
  "arrow-up-right": "<path d=\"M7 7h10v10\" /><path d=\"M7 17 17 7\" />",
  "x": "<path d=\"M18 6 6 18\" /><path d=\"m6 6 12 12\" />",
  "book-open": "<path d=\"M12 5v16\" /><path d=\"M20.001 19A2 2 0 0022 17V5a2 2 0 00-1.999-2L16 3.002A5 5 0 0012 5a5 5 0 00-4-2H4a2 2 0 00-2 2v12a2 2 0 001.999 2H8a5 5 0 014 2 5 5 0 014-2z\" />",
  "chevron-left": "<path d=\"m15 18-6-6 6-6\" />",
  "chevron-right": "<path d=\"m9 18 6-6-6-6\" />",
  "house": "<path d=\"M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8\" /><path d=\"M3 10a2 2 0 0 1 .709-1.528l7-6a2 2 0 0 1 2.582 0l7 6A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z\" />",
  "image-plus": "<path d=\"M16 5h6\" /><path d=\"M19 2v6\" /><path d=\"M21 11.5V19a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h7.5\" /><path d=\"m21 15-3.086-3.086a2 2 0 0 0-2.828 0L6 21\" /><circle cx=\"9\" cy=\"9\" r=\"2\" />",
  "pencil": "<path d=\"M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z\" /><path d=\"m15 5 4 4\" />",
  "server": "<rect width=\"20\" height=\"8\" x=\"2\" y=\"2\" rx=\"2\" ry=\"2\" /><rect width=\"20\" height=\"8\" x=\"2\" y=\"14\" rx=\"2\" ry=\"2\" /><line x1=\"6\" x2=\"6.01\" y1=\"6\" y2=\"6\" /><line x1=\"6\" x2=\"6.01\" y1=\"18\" y2=\"18\" />",
  "settings": "<path d=\"M9.671 4.136a2.34 2.34 0 0 1 4.659 0 2.34 2.34 0 0 0 3.319 1.915 2.34 2.34 0 0 1 2.33 4.033 2.34 2.34 0 0 0 0 3.831 2.34 2.34 0 0 1-2.33 4.033 2.34 2.34 0 0 0-3.319 1.915 2.34 2.34 0 0 1-4.659 0 2.34 2.34 0 0 0-3.32-1.915 2.34 2.34 0 0 1-2.33-4.033 2.34 2.34 0 0 0 0-3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319-1.915\" /><circle cx=\"12\" cy=\"12\" r=\"3\" />",
  "sliders-horizontal": "<path d=\"M10 5H3\" /><path d=\"M12 19H3\" /><path d=\"M14 3v4\" /><path d=\"M16 17v4\" /><path d=\"M21 12h-9\" /><path d=\"M21 19h-5\" /><path d=\"M21 5h-7\" /><path d=\"M8 10v4\" /><path d=\"M8 12H3\" />"
};
 function iconize(){root.querySelectorAll('i[data-lucide]').forEach(el=>{
  const name=el.dataset.lucide,svg=document.createElementNS('http://www.w3.org/2000/svg','svg');
  svg.setAttribute('viewBox','0 0 24 24');svg.setAttribute('fill','none');svg.setAttribute('stroke','currentColor');svg.setAttribute('stroke-width','2');svg.setAttribute('stroke-linecap','round');svg.setAttribute('stroke-linejoin','round');svg.setAttribute('aria-hidden','true');svg.setAttribute('class',el.className);svg.dataset.icon=name;svg.innerHTML=iconNodes[name]||iconNodes.umbrella;el.replaceWith(svg);
 });}
 function request(action,data={}){return new Promise((resolve,reject)=>{
  const id=++nextId;pending.set(id,{resolve,reject});
  if(!window.BainiaoNative){pending.delete(id);reject(new Error('请在千机伞 App 中打开此页面。'));return;}
  window.BainiaoNative.dispatch(JSON.stringify({id,action,data}));
 });}
 function feedback(text,error=false){get('bn-feedback').textContent=text;get('bn-feedback').hidden=!text;get('bn-feedback').classList.toggle('bn-feedback-error',error);}
 function act(fn){return async event=>{try{await fn(event);}catch(error){if(get('bn-connection-dialog').open){get('bn-connection-error').textContent=error.message;get('bn-connection-error').hidden=false;}else feedback(error.message,true);}};}
 function resetHttpConfirmation(){get('bn-http-confirm').hidden=true;get('bn-http-check').checked=false;}
 function closeEdit(){get('bn-connection-dialog').close();editDirty=false;resetHttpConfirmation();}
 function fillEdit(){get('bn-edit-url').value=state.url||'';get('bn-username').value=state.username||'';get('bn-password').value=state.password||'';}
 function openEdit(){editDirty=false;resetHttpConfirmation();fillEdit();get('bn-connection-error').hidden=true;get('bn-connection-dialog').showModal();}
 function setConnectionStatus(kind,text){
  const status=get('bn-connection-status'),refresh=get('bn-status-refresh');status.textContent=text;status.dataset.state=kind;
  root.querySelector('.bn-connection').dataset.state=kind;refresh.disabled=kind==='checking';refresh.setAttribute('aria-busy',String(kind==='checking'));
  refresh.setAttribute('aria-label',text+'，'+(state.url?'刷新酒馆和插件状态':'添加酒馆地址'));refresh.title=state.url?'点击刷新酒馆和插件状态':'添加酒馆地址';
 }
 function resetStatus(){statusRequest=null;setConnectionStatus('idle',state.url?'待检查':'未设置');get('bn-plugin-list').replaceChildren();get('bn-plugin-list').append(Object.assign(document.createElement('p'),{className:'bn-inline-note',textContent:state.url?'点击上方状态可刷新插件信息。':'添加连接后自动读取插件状态。'}));get('bn-plugin-message').hidden=true;}
 const pages = ['system', 'network', 'display', 'guide'];
 function showView(view) {
  currentView = view;
  root.dataset.view = view;
  get('bn-home').hidden = view !== 'home';
  for (const page of pages) get('bn-' + page + '-page').hidden = view !== page;
  feedback('');
  updateLoadingPreview();
  window.scrollTo(0, 0);
  if (view === 'home') refreshThemes();
 }

 window.BainiaoApp = {
  ready: false,
  resolve(id, result) {
   const task = pending.get(id);
   if (!task) return;
   pending.delete(id);
   if (result.ok) task.resolve(result.value);
   else task.reject(new Error(result.error || '操作未完成，请重试。'));
  },
  back() {
   if (get('bn-update-dialog').open) closeUpdate();
   else if (get('bn-connection-dialog').open) closeEdit();
   else if (currentView !== 'home') showView(currentView === 'guide' ? 'system' : 'home');
   else return false;
   return true;
  },
  updateChanged(value) {
   state.appUpdate = value;
   updateActionBusy = false;
   renderUpdate();
  },
  stateChanged(value) {
   if (value.browserOpen === false && state.browserOpen === true) {
    themeRead++;
    themeList = {open:false, ready:false, options:[]};
   }
   state = {...state, ...value};
   render();
  },
  setVisible(visible) {
   state.hostVisible = visible;
   root.dataset.hostVisible = String(visible && !state.overlayOnly);
   ensureHomeStatus();
   updateLoadingPreview();
   if (visible && window.BainiaoApp.ready && !state.overlayOnly) refreshThemes();
  },
  themesReady() {
   if (currentView === 'home' && state.hostVisible !== false && !state.overlayOnly) refreshThemes();
  },
  presentUpdate(overlayOnly, notice) {
   setUpdateMode(overlayOnly);
   if (!get('bn-update-dialog').open) {
    updateNotice = notice;
    openUpdate();
   }
  },
  endUpdatePresentation() {
   get('bn-update-dialog').close();
   setUpdateMode(false);
  },
 };
 function ensureHomeStatus(){
  if(!homeStatusStarted&&window.BainiaoApp.ready&&!state.overlayOnly&&state.hostVisible!==false&&state.url){homeStatusStarted=true;act(refreshStatus)();}
 }
 function setUpdateMode(overlayOnly){
  state.overlayOnly=overlayOnly;document.documentElement.dataset.updateOnly=String(overlayOnly);
  root.dataset.hostVisible=state.hostVisible!==false&&!overlayOnly?'true':'false';
  updateLoadingPreview();ensureHomeStatus();
 }
 function render(){
  applyHomeTheme();
  setUpdateMode(state.overlayOnly===true);

  get('bn-browser-back').hidden=state.browserCanGoBack!==true;
  get('bn-url').value=state.url||'';if(get('bn-connection-dialog').open&&!editDirty)fillEdit();
  for(const [id,key,defaultValue] of [['bn-keepalive','keepalive',true],['bn-screen-on','keepScreenOn',true],['bn-status-bar','showStatusBar',true],['bn-reply-notifications','replyNotifications',false],['bn-ball-enabled','ballEnabled',false],['bn-perf-monitor','perfMonitor',false],['bn-verbose-log','verboseLog',false]])get(id).checked=typeof state[key]==='boolean'?state[key]:defaultValue;
  const browserOpen=state.browserOpen===true,closeButton=get('bn-close-browser'),closeBusy=closeButton.dataset.busy==='true';get('bn-enter-label').textContent=browserOpen?'返回酒馆':'进入酒馆';closeButton.disabled=!browserOpen||closeBusy;closeButton.setAttribute('aria-busy',String(closeBusy));
  get('bn-ball-size').value=state.ballSize||48;get('bn-size-value').textContent=(state.ballSize||48)+' px';get('bn-ball-opacity').value=state.ballOpacity||90;get('bn-opacity-value').textContent=(state.ballOpacity||90)+'%';get('bn-ball-position').value=state.ballPosition||'right-bottom';
  const ball=get('bn-ball-sample');const previewSize=Math.min(52,Math.max(44,state.ballSize||48));ball.style.width=ball.style.height=previewSize+'px';ball.style.opacity=(state.ballOpacity||90)/100;ball.style.borderRadius=state.ballShape==='rounded'?'12px':'50%';if(state.ballImage)ball.replaceChildren(Object.assign(document.createElement('img'),{src:state.ballImage,alt:''}));
  root.querySelectorAll('[data-ball-shape]').forEach(el=>el.setAttribute('aria-pressed',String(el.dataset.ballShape===(state.ballShape||'circle'))));root.querySelectorAll('[data-icon]').forEach(el=>el.setAttribute('aria-pressed',String(el.dataset.icon===(state.icon||'ink'))));
  get('bn-icon-description').textContent=names[state.icon]||names.ink;get('bn-current-icon').dataset.style=state.icon||'ink';get('bn-current-icon').innerHTML=state.icon==='stone'?'<img src="icon-stone.png" alt="">':state.icon==='bluebird'?'<img src="icon-bluebird.jpg" alt="">':state.icon==='redbird'?'<img src="icon-redbird.jpg" alt="">':'<i data-lucide="umbrella"></i>';
  get('bn-frame-summary').textContent=state.frameRate?state.frameRate+' fps':'跟随系统';get('bn-idle-summary').textContent=['关闭','普通','防烧屏'][state.idleMode||0];get('bn-version').textContent=state.version||'';get('bn-app-update-version').textContent=state.version?'v'+state.version:'';
  root.querySelectorAll('[data-frame]').forEach(el=>el.setAttribute('aria-pressed',String(Number(el.dataset.frame)===(state.frameRate||0))));root.querySelectorAll('[data-idle]').forEach(el=>el.setAttribute('aria-pressed',String(Number(el.dataset.idle)===(state.idleMode||0))));
  get('bn-loading-animation-description').textContent=state.loadingAnimationCustom?'自定义 GIF':'小鸽子';get('bn-loading-animation-reset').disabled=!state.loadingAnimationCustom;updateLoadingPreview();
  renderNetwork();renderThemes();renderUpdate();iconize();
 }
 function renderNetwork(){
  get('bn-open-external').checked=state.openExternal!==false;
  get('bn-cgnat').checked=state.allowCgnat!==false;
  get('bn-login-defaults').textContent=(state.defaultLoginHosts||[]).join('、');
  renderNetworkEntries('bn-login-items','login',state.loginHosts||[]);
  renderNetworkEntries('bn-trusted-items','http',state.trustedHttp||[]);
  get('bn-cutout-settings').hidden=state.cutoutAvailable!==true;
  root.querySelectorAll('[data-cutout]').forEach(button=>button.setAttribute('aria-pressed',String(Number(button.dataset.cutout)===(state.cutoutMode||0))));
 }
 function renderNetworkEntries(id,type,values){
  const list=get(id);list.replaceChildren();
  for(const value of values){
   const row=Object.assign(document.createElement('div'),{className:'bn-network-entry'});
   const text=Object.assign(document.createElement('span'),{textContent:value});
   const remove=Object.assign(document.createElement('button'),{type:'button',textContent:'移除'});
   remove.setAttribute('aria-label','移除 '+value);
   remove.onclick=act(()=>changeNetworkEntry(type,value,true));
   row.append(text,remove);list.append(row);
  }
 }
 async function changeNetworkEntry(type,value,remove){
  state={...state,...await request('networkEntry',{type,value,remove})};render();
 }
 function renderThemes(){
  get('bn-theme-follow').checked=state.themeLinkage===true;get('bn-theme-summary').textContent=state.themeLinkage?'跟随系统':'未开启';
  const missing=[];
  for(const [id,key,label]of [['bn-light-theme','lightTheme','浅色'],['bn-dark-theme','darkTheme','深色']]){
   const select=get(id),value=state[key]||'',options=themeList.options||[],available=options.some(option=>option.value===value);
   select.replaceChildren(new Option('请选择主题',''));
   for(const option of options)select.add(new Option(option.label,option.value));
   if(value&&!available)select.add(new Option('未找到：'+value,value));
   select.value=value;select.disabled=!themeList.ready;
   if(!value||!available)missing.push(label+(value?'主题已不存在':'主题未选择'));
  }
  get('bn-theme-hint').textContent=!themeList.open?'先进入酒馆，读取已保存的主题。':themeList.controlAvailable&&!themeList.options.length?'暂未找到已保存的主题，请先在酒馆保存主题。':!themeList.ready?'酒馆尚未就绪，请先进入酒馆完成加载。':missing.length?missing.join('；')+'，请选择已保存的主题。':'系统变为浅色或深色时，应用对应主题。';
 }
 async function refreshThemes(){
  const read=++themeRead;
  try{const value=await request('themes');if(read!==themeRead)return;themeList=value;renderThemes();}
  catch(error){if(read===themeRead)get('bn-theme-hint').textContent=error.message;}
 }
 get('bn-theme-linkage').addEventListener('toggle',()=>{if(get('bn-theme-linkage').open)refreshThemes();});
 for(const [id,key]of [['bn-theme-follow','themeLinkage'],['bn-light-theme','lightTheme'],['bn-dark-theme','darkTheme']])get(id).onchange=act(async()=>{try{await setPreference(key,id==='bn-theme-follow'?get(id).checked:get(id).value);}catch(error){renderThemes();throw error;}});
 async function setPreference(key,value){const updated=await request('setting',{key,value});state={...state,[key]:value,...updated};render();}
 function panel(button,content){get(button).onclick=()=>{const open=get(content).hidden;get(content).hidden=!open;get(button).setAttribute('aria-expanded',String(open));updateLoadingPreview();};}
 panel('bn-ball-style-toggle','bn-ball-editor');panel('bn-icon-toggle','bn-icon-editor');panel('bn-loading-animation-toggle','bn-loading-animation-editor');
 function updateLoadingPreview(){
  const image=get('bn-loading-animation-preview'),still=get('bn-loading-animation-still');
  const visible=currentView==='home'&&get('bn-preferences').open&&!get('bn-loading-animation-editor').hidden&&!document.hidden&&root.dataset.hostVisible!=='false';
  if(!visible){image.onload=null;image.removeAttribute('src');still.getContext('2d').clearRect(0,0,96,96);delete still.dataset.source;return;}
  const url=state.loadingAnimationUrl;if(!url)return;
  image.hidden=reducedMotion.matches;still.hidden=!reducedMotion.matches;
  if(reducedMotion.matches){
   if(still.dataset.source===url)return;
   const freeze=()=>{const context=still.getContext('2d');context.clearRect(0,0,96,96);context.drawImage(image,0,0,96,96);still.dataset.source=url;image.onload=null;image.removeAttribute('src');};
   image.onload=freeze;if(image.getAttribute('src')===url&&image.complete&&image.naturalWidth){freeze();return;}
  }else image.onload=null;
  if(image.getAttribute('src')!==url)image.src=url;
 }
 get('bn-preferences').addEventListener('toggle',updateLoadingPreview);document.addEventListener('visibilitychange',updateLoadingPreview);
 if(reducedMotion.addEventListener)reducedMotion.addEventListener('change',updateLoadingPreview);else reducedMotion.addListener(updateLoadingPreview);
 function renderUpdate(){
  const value=state.appUpdate;
  if(!value){const phase=state.appUpdateCheck||'unknown',button=get('bn-app-update');button.disabled=phase==='checking';button.dataset.state=phase;get('bn-app-update-label').textContent=phase==='checking'?'正在检查…':phase==='current'?'已是最新':phase==='available'?'有更新':phase==='error'?'检查失败，重试':'检查更新';return;}

  const phase=value.phase,downloading=phase==='downloading'||phase==='cancelling',dialog=get('bn-update-dialog'),primary=get('bn-update-primary'),button=get('bn-app-update');
  dialog.dataset.phase=phase;
  get('bn-update-title').textContent=downloading?'正在下载更新':phase==='permission'?'允许安装更新':phase==='ready'?'准备安装':phase==='error'?'下载未完成':phase==='cancelled'?'下载已取消':'发现新版本';
  get('bn-update-meta').textContent=[value.version,value.size].filter(Boolean).join(' · ');
  get('bn-update-notes').textContent=value.notes||'';get('bn-update-notes').hidden=updateNotice||phase!=='available'||!value.notes;
  get('bn-update-download').hidden=!downloading;
  get('bn-update-progress').value=Math.max(0,Math.min(100,Number(value.percent)||0));get('bn-update-percent').textContent=(Number(value.percent)||0)+'%';
  get('bn-update-progress-label').textContent=phase==='cancelling'?'正在取消…':'下载安装包';
  get('bn-update-transferred').textContent=[value.downloaded,value.size].filter(Boolean).join(' / ');
  get('bn-update-message').textContent=value.message||'';get('bn-update-message').hidden=!value.message||phase==='cancelling';
  primary.hidden=downloading;primary.disabled=updateActionBusy;primary.textContent=updateNotice?'查看更新':phase==='permission'?'去设置':phase==='ready'?'安装更新':phase==='error'||phase==='cancelled'?'重新下载':'下载并安装';
  get('bn-update-cancel').textContent=updateNotice?'稍后':downloading?'取消下载':phase==='available'||phase==='permission'?'稍后':'关闭';
  button.disabled=phase==='cancelling';button.dataset.state=downloading?'downloading':'available';get('bn-app-update-label').textContent=phase==='cancelling'?'取消中…':downloading?'正在下载…':phase==='ready'||phase==='permission'?'待安装':'有更新';
 }
 function openUpdate(){renderUpdate();if(!get('bn-update-dialog').open)get('bn-update-dialog').showModal();}
 function closeUpdate(){
  const phase=state.appUpdate?.phase;
  if(phase==='downloading'||(updateActionBusy&&updateOperation==='download'))request('appUpdateAction',{operation:'cancel'}).catch(error=>feedback(error.message,true));
  get('bn-update-dialog').close();updateNotice=false;
  request('appUpdateAction',{operation:'dismiss'}).catch(()=>{});
  if(!state.overlayOnly)get('bn-app-update').focus({preventScroll:true});
 }
 get('bn-update-close').onclick=closeUpdate;get('bn-update-cancel').onclick=closeUpdate;
 get('bn-update-dialog').addEventListener('cancel',event=>{event.preventDefault();closeUpdate();});
 get('bn-update-dialog').addEventListener('click',event=>{if(event.target!==event.currentTarget)return;const rect=event.currentTarget.getBoundingClientRect();if(event.clientX<rect.left||event.clientX>rect.right||event.clientY<rect.top||event.clientY>rect.bottom)closeUpdate();});
 get('bn-update-primary').onclick=async()=>{
  if(updateActionBusy)return;
  if(updateNotice){updateNotice=false;renderUpdate();return;}
  const phase=state.appUpdate?.phase,operation=phase==='permission'?'permission':phase==='ready'?'install':'download';
  updateActionBusy=true;updateOperation=operation;renderUpdate();
  try{await request('appUpdateAction',{operation});if(operation!=='download'){updateActionBusy=false;renderUpdate();}}
  catch(error){updateActionBusy=false;get('bn-update-message').textContent=error.message;get('bn-update-message').hidden=false;get('bn-update-primary').disabled=false;}
 };
 get('bn-app-update').onclick=async()=>{
  if(state.appUpdate){updateNotice=false;openUpdate();return;}
  const button=get('bn-app-update'),label=get('bn-app-update-label'),status=get('bn-app-update-status');button.disabled=true;button.dataset.state='checking';label.textContent='正在检查…';status.hidden=true;
  try{const result=await request('checkUpdates');const available=(result.message||'').startsWith('发现新版本 ');state.appUpdateCheck=available?'available':'current';button.dataset.state=state.appUpdateCheck;label.textContent=available?'有更新':'已是最新';}
  catch(error){state.appUpdateCheck='error';button.dataset.state='error';label.textContent='检查失败，重试';status.textContent=error.message;status.hidden=false;}
  finally{button.disabled=false;}
 };
 get('bn-loading-animation-upload').onclick=act(()=>request('pickImage',{target:'loading'}));
 get('bn-loading-animation-reset').onclick=act(async()=>{state={...state,...await request('resetLoadingAnimation')};render();feedback('已恢复默认小鸽子');});
 get('bn-connection-edit').onclick=openEdit;get('bn-connection-cancel').onclick=closeEdit;get('bn-connection-dialog').addEventListener('cancel',()=>{editDirty=false;});
 for(const id of ['bn-edit-url','bn-username','bn-password'])get(id).oninput=()=>{editDirty=true;if(id==='bn-edit-url')resetHttpConfirmation();};
 get('bn-connection-form').onsubmit=act(async event=>{
  event.preventDefault();const url=get('bn-edit-url').value.trim();
  try{const parsed=new URL(url);if(!['http:','https:'].includes(parsed.protocol)||!parsed.hostname||parsed.username||parsed.password)throw Error();}catch{throw new Error('请填写完整的 http:// 或 https:// 酒馆地址。');}
  const saved=await request('saveConnection',{url,username:get('bn-username').value,password:get('bn-password').value,trustHttp:get('bn-http-check').checked});
  if(saved.requiresHttpTrust){
   get('bn-http-message').textContent='允许通过明文 HTTP 连接 '+saved.requiresHttpTrust;
   get('bn-http-confirm').hidden=false;get('bn-http-check').focus();return;
  }
  state={...state,...saved};editDirty=false;render();closeEdit();resetStatus();feedback('连接已保存');act(refreshStatus)();
 });
 async function connectionAction(operation) {
  const value = await request('connectionAction', {operation});
  state = {...state, ...value};
  editDirty = false;
  render();
  fillEdit();
  get('bn-connection-error').hidden = true;
  resetStatus();
  if (operation === 'delete') {
   closeEdit();
   feedback('本机链接已删除');
  } else feedback('已退出酒馆登录');
 }
 get('bn-logout').onclick = act(() => connectionAction('logout'));
 get('bn-delete-connection').onclick = act(() => connectionAction('delete'));
 get('bn-clear-cache').onclick = act(async () => {
  await request('connectionAction', {operation:'cache'});
  get('bn-connection-error').textContent = '网页缓存已清空，登录保留。';
  get('bn-connection-error').hidden = false;
 });
 get('bn-enter').onclick = act(async () => {
  if (!state.url || state.connectionAllowed === false) return openEdit();
  await request('saveAddress', {url:get('bn-url').value});
  const value = await request('enter');
  state = {...state, ...value};
  render();
 });
 get('bn-close-browser').onclick = act(async () => {
  const button = get('bn-close-browser');
  if (button.dataset.busy === 'true' || button.disabled) return;
  button.dataset.busy = 'true';
  render();
  try {
   const value = await request('closeBrowser');
   state = {...state, ...value};
   feedback('酒馆页面已关闭');
  } finally {
   delete button.dataset.busy;
   render();
  }
 });
 const pluginIdentity=plugin=>String(plugin.id||plugin.packageName||'').toLowerCase();
 function renderPlugins(value){
  const health=value.health,healthId=String(health?.plugin?.id||'st-bainiaodata').toLowerCase();const plugins=Array.isArray(value.plugins)?value.plugins:[];
  const installed=plugins.find(plugin=>pluginIdentity(plugin)===healthId);const rows=[];
  rows.push({name:'白鳥 data',plugin:installed,white:true});for(const plugin of plugins)if(plugin!==installed)rows.push({name:plugin.packageName||plugin.name||plugin.directory,plugin});
  const list=get('bn-plugin-list');list.replaceChildren();
  for(const row of rows){const item=document.createElement('div');item.className='bn-plugin-item';item.dataset.plugin=row.white?healthId:pluginIdentity(row.plugin)||row.plugin.directory;const copy=document.createElement('div');copy.className='bn-plugin-copy';const title=document.createElement('strong');title.textContent=row.name;const status=document.createElement('p');
   if(row.white){const running=health?.ok?String(health.plugin?.version||''):'';const disk=String(row.plugin?.version||'');status.textContent=running&&disk&&running!==disk?'运行 '+running+' · 已安装 '+disk:running?'运行 '+running:disk?'已安装 '+disk+' · 未连接':value.healthError||'未连接';}else status.textContent='已安装'+(row.plugin.version?' '+row.plugin.version:'');
   copy.append(title,status);item.append(copy);
   const canUpdate=typeof row.plugin?.canUpdate==='boolean'?row.plugin.canUpdate:Boolean(row.plugin?.remoteUrl);
   if(row.plugin?.directory&&canUpdate){const button=document.createElement('button');button.type='button';button.className='bn-plugin-update';button.dataset.updatePlugin=row.plugin.directory;button.textContent='更新';button.onclick=act(async()=>{button.disabled=true;button.textContent='检查中';get('bn-plugin-message').hidden=true;feedback('');try{const updated=await request('updatePlugin',{directory:row.plugin.directory});if(updated.plugin)Object.assign(row.plugin,updated.plugin);renderPlugins(value);const unchanged=updated.plugin?.isUpToDate===true,missingDependencies=health?.capabilities?.serverPluginManagement===true&&updated.plugin?.dependencyStatus?.needsInstall===true;get('bn-plugin-message').textContent=missingDependencies?(unchanged?'插件代码已是最新版本，请在服务器安装缺少的依赖后再重启酒馆。':'插件代码已更新，请在服务器安装缺少的依赖后再重启酒馆。'):unchanged?'已是最新版本。':updated.restartRecommended?'已拉取更新，重启酒馆后生效。':'插件已更新。';get('bn-plugin-message').hidden=false;}finally{button.disabled=false;button.textContent='更新';}});item.append(button);}
   list.append(item);
  }
  if(value.pluginsError){get('bn-plugin-message').textContent=value.pluginsError;get('bn-plugin-message').hidden=false;}else get('bn-plugin-message').hidden=true;
 }
 async function refreshStatus(){
  if(!state.url){openEdit();return;}if(statusRequest)return;
  const current={};statusRequest=current;setConnectionStatus('checking','检查中');
  try{const value=await request('status');if(statusRequest!==current)return;setConnectionStatus('ok','已连接');renderPlugins(value);feedback('');}
  catch(error){if(statusRequest!==current)return;setConnectionStatus('error',error.message.includes('登录')?'待登录':'未连接');get('bn-plugin-list').replaceChildren();throw error;}
  finally{if(statusRequest===current)statusRequest=null;}
 }
 get('bn-status-refresh').onclick=act(refreshStatus);
 for(const [id,key]of [['bn-keepalive','keepalive'],['bn-screen-on','keepScreenOn'],['bn-status-bar','showStatusBar'],['bn-reply-notifications','replyNotifications'],['bn-ball-enabled','ballEnabled'],['bn-perf-monitor','perfMonitor'],['bn-verbose-log','verboseLog']])get(id).onchange=act(async()=>{try{await setPreference(key,get(id).checked);}catch(error){render();throw error;}});
 for(const [id,key]of [['bn-ball-size','ballSize'],['bn-ball-opacity','ballOpacity'],['bn-ball-position','ballPosition']]){get(id).oninput=()=>{if(id==='bn-ball-size')get('bn-size-value').textContent=get(id).value+' px';if(id==='bn-ball-opacity')get('bn-opacity-value').textContent=get(id).value+'%';};get(id).onchange=act(()=>setPreference(key,id==='bn-ball-position'?get(id).value:Number(get(id).value)));}
 root.querySelectorAll('[data-ball-shape]').forEach(el=>el.onclick=act(()=>setPreference('ballShape',el.dataset.ballShape)));root.querySelectorAll('[data-icon]').forEach(el=>el.onclick=act(()=>setPreference('icon',el.dataset.icon)));
 get('bn-ball-upload').onclick=act(()=>request('pickImage',{target:'ball'}));get('bn-icon-upload').onclick=act(()=>request('pickImage',{target:'shortcut'}));
 for (const page of pages) {
  get('bn-'+page+'-open').onclick=()=>showView(page);
  get('bn-'+page+'-back').onclick=()=>showView(page==='guide'?'system':'home');
 }
 get('bn-network-connection').onclick=openEdit;
 get('bn-connection-guide').onclick=()=>{closeEdit();showView('guide');};
 get('bn-browser-back').onclick=act(()=>request('browserGoBack'));
 get('bn-open-external').onchange=act(()=>setPreference('openExternal',get('bn-open-external').checked));
 get('bn-cgnat').onchange=act(()=>setPreference('allowCgnat',get('bn-cgnat').checked));
 for(const [form,input,type] of [['bn-login-form','bn-login-input','login'],['bn-trust-form','bn-trust-input','http']]){
  get(form).onsubmit=act(async event=>{event.preventDefault();await changeNetworkEntry(type,get(input).value.trim(),false);get(input).value='';});
 }
 root.querySelectorAll('[data-cutout]').forEach(button=>button.onclick=act(()=>setPreference('cutoutMode',Number(button.dataset.cutout))));
 for(const fps of [0,20,30,45,60,90,120]){const button=document.createElement('button');button.type='button';button.dataset.frame=String(fps);button.textContent=fps?String(fps):'默认';button.onclick=act(()=>setPreference('frameRate',fps));get('bn-frame-options').append(button);}
 get('bn-frame-save').onclick=act(async()=>{const value=Number(get('bn-frame-custom').value);if(!Number.isInteger(value)||value<5||value>240)throw new Error('请输入 5–240 之间的帧率。');await setPreference('frameRate',value);});
 root.querySelectorAll('[data-idle]').forEach(button=>button.onclick=act(()=>setPreference('idleMode',Number(button.dataset.idle))));
 async function diagnostic(kind){const output=get('bn-diagnostic-output');output.hidden=false;output.textContent='正在读取…';try{const value=await request('diagnostic',{kind});output.textContent=value.text||'暂无记录。';}catch(error){output.textContent=error.message;}}
 get('bn-view-log').onclick=act(()=>diagnostic('log'));get('bn-view-report').onclick=act(()=>diagnostic('report'));get('bn-export-log').onclick=act(()=>request('exportLog'));get('bn-view-crashes').onclick=act(()=>diagnostic('crashes'));get('bn-battery-settings').onclick=act(()=>request('systemPermission',{target:'battery'}));get('bn-notification-settings').onclick=act(()=>request('systemPermission',{target:'notifications'}));
 get('bn-license').ontoggle=act(async()=>{if(get('bn-license').open&&!get('bn-license-content').textContent){const texts=await Promise.all(['LICENSE.txt','ASSET-LICENSES.txt'].map(async name=>(await fetch(name)).text()));get('bn-license-content').textContent=texts.join('\n\n');}});
 iconize();
 request('state').then(value => {
  state = value;
  render();
  resetStatus();
  window.BainiaoApp.ready = true;
  ensureHomeStatus();
  if (!state.overlayOnly && state.hostVisible !== false) refreshThemes();
  if (state.updatePresentation) {
   updateNotice = state.updatePresentation === 'notice';
   openUpdate();
  }
  request('localReady').catch(() => {});
 }).catch(error => feedback(error.message, true));
})();
