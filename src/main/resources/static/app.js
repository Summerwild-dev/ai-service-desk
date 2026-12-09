const app = document.querySelector('#app');
const modal = document.querySelector('#modal');
const notice = document.querySelector('#notice');
const alertStack = document.querySelector('#ticket-alerts');
const roles = {USER:'提交人',SUPPORT:'客服',ADMIN:'管理员',SYSTEM:'系统'};
const statuses = {ACTIVE:'未结工单',PENDING:'待分配',PROCESSING:'处理中',WAITING_CONFIRMATION:'待确认',COMPLETED:'已完成',CLOSED:'已取消'};
const categories = {ACCOUNT:'账号问题',TECHNICAL:'技术故障',FUNCTION:'功能咨询',OTHER:'其他'};
const priorities = {LOW:'低',NORMAL:'普通',HIGH:'高',URGENT:'紧急'};
const events = {CREATE:'创建工单',ASSIGN:'分配客服',REPLY:'回复',STATUS_CHANGE:'状态变更',PRIORITY_CHANGE:'修改优先级',CLOSE:'取消工单'};
function readStorage(name,key) {
  try { return window[name].getItem(key); } catch { return null; }
}
function writeStorage(name,key,value) {
  try {
    if (value===null) window[name].removeItem(key);
    else window[name].setItem(key,value);
  } catch {
    // The current page can still work when browser storage is disabled.
  }
}
const state = {
  token:readStorage('sessionStorage','desk-token'),
  sessionId:0,
  user:null,view:'tickets',filters:{},page:1,
  sidebarCollapsed:readStorage('localStorage','desk-sidebar-collapsed')==='true',
  historyCollapsed:readStorage('localStorage','desk-history-collapsed')==='true',
  composerCollapsed:readStorage('localStorage','desk-composer-collapsed')==='true'
};
let revision = 0;
let socket;
let reconnect;
let refreshTimer;
let toastTimer;
let chatRequest;
let readObserver;
let activityKey;
let ticketActivity={};
let alertId=0;
let refreshingAfterInteraction=false;
const ticketReplies=new Map();
const esc = value => String(value ?? '').replace(/[&<>"']/g, char => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[char]));
const date = value => value ? esc(String(value).replace('T',' ').slice(0,16)) : '—';
const same = (a,b) => a != null && b != null && String(a) === String(b);
const ticketPath = no => '/ticket/'+encodeURIComponent(no);
const conversationPath = id => '/ai/conversation/'+encodeURIComponent(id);
const option = (items,selected,placeholder) => (placeholder ? '<option value="">'+esc(placeholder)+'</option>' : '')+Object.entries(items).map(([key,label])=>'<option value="'+esc(key)+'" '+(same(key,selected)?'selected':'')+'>'+esc(label)+'</option>').join('');
const button = (label,action,value='',style='') => '<button type="button" class="'+style+'" data-action="'+action+'" data-value="'+esc(value)+'">'+esc(label)+'</button>';
const status = value => '<span class="chip" data-status="'+esc(value)+'">'+esc(statuses[value] || value)+'</span>';
function toast(message) {
  notice.textContent = message;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(()=>notice.textContent='',4500);
}
function advanceSession() {
  state.sessionId++;
  revision++;
  refreshingAfterInteraction=false;
  clearTimeout(reconnect); clearTimeout(refreshTimer);
  const previousSocket=socket;
  socket=null;
  previousSocket?.close();
  chatRequest?.abort(); chatRequest=null;
  ticketReplies.clear();
  readObserver?.disconnect();
  activityKey=null;
  ticketActivity={};
  alertStack?.replaceChildren();
}
function saveToken(token) {
  state.token=token;
  writeStorage('sessionStorage','desk-token',token);
}
function logout(message) {
  advanceSession();
  saveToken(null);
  state.user=null; state.view='tickets'; state.thread=null; state.ticket=null;
  state.filters={};state.page=1;
  state.linkedTicket=null;state.aiFromTickets=false;state.detail=null;
  if (modal.open) modal.close();
  login(message);
}
function requireSession(sessionId) {
  if (sessionId!==state.sessionId) throw new DOMException('登录会话已变更','AbortError');
}
function jwtExpiration(token) {
  try {
    const parts=token.split('.');
    if (parts.length!==3 || !/^[A-Za-z0-9_-]+$/.test(parts[1])) return;
    const payload=atob(parts[1].replace(/-/g,'+').replace(/_/g,'/'));
    const bytes=Uint8Array.from(payload, char=>char.charCodeAt(0));
    const {exp}=JSON.parse(new TextDecoder().decode(bytes));
    if (Number.isFinite(exp)) return exp;
  } catch {
    // Only a readable numeric expiration can be compared.
  }
}
function acceptRenewal(response) {
  const renewed=response.headers.get('X-Access-Token')?.trim();
  if (!renewed || renewed===state.token) return;
  if (jwtExpiration(renewed)>jwtExpiration(state.token)) saveToken(renewed);
}
function parseJson(text) {
  // Preserve the decimal representation of Java Long values before JS rounds them.
  return JSON.parse(text.replace(/"(?:[^"\\]|\\.)*"|-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?/g, part =>
    /^-?\d{16,}$/.test(part) ? '"'+part+'"' : part));
}
async function request(path,{method='GET',body,signal}={}) {
  const sessionId=state.sessionId;
  const token = state.token;
  const headers = {Accept:'application/json'};
  if (token) headers.Authorization='Bearer '+token;
  if (body !== undefined) headers['Content-Type']='application/json';
  let response;
  try { response = await fetch('/api'+path,{method,headers,body:JSON.stringify(body),signal}); }
  catch (error) {
    requireSession(sessionId);
    if (error.name==='AbortError') throw error;
    throw new Error('服务器异常');
  }
  requireSession(sessionId);
  if (response.status===401 && token && state.token===token) {
    logout('登录已过期，请重新登录。');
    // The login page already shows the reason. Stop handling the old request.
    requireSession(sessionId);
  }
  if (token) acceptRenewal(response);
  if (response.status>=500) throw new Error('服务器异常');
  let result;
  try { result=parseJson(await response.text()); }
  catch {
    requireSession(sessionId);
    throw new Error('服务器异常');
  }
  requireSession(sessionId);
  if (!response.ok || result.code!==1) throw new Error(result.message || '请求失败');
  return result.data;
}
function login(message='') {
  app.innerHTML = `<main class="login"><section class="login-card"><div class="brand"><span class="mark" aria-hidden="true">AI</span> AI Service Desk</div><h1>登录工作台</h1><form class="stack" data-form="login"><label>用户名<input name="username" autocomplete="username" required></label><label>密码<input name="password" type="password" autocomplete="current-password" required></label><div class="error" role="alert">${esc(message)}</div><button class="primary">登录</button><small id="backend-status" role="status"></small></form></section></main>`;
  void checkBackend(document.querySelector('#backend-status'));
}
async function checkBackend(label) {
  const controller=new AbortController();
  const timer=setTimeout(()=>controller.abort(),4000);
  try {
    const response=await fetch('/api/user/me',{signal:controller.signal});
    if (response.status===401) return;
  } catch {
    // Use the same message for a failed request or an unreachable backend.
  } finally {
    clearTimeout(timer);
  }
  label.textContent='服务器异常';
}
function activity() {
  const key='desk-ticket-activity:'+state.user.id;
  if (activityKey!==key) {
    activityKey=key;
    try { ticketActivity=JSON.parse(readStorage('localStorage',key)||'{}')||{}; }
    catch { ticketActivity={}; }
  }
  return ticketActivity;
}
function saveActivity() {
  writeStorage('localStorage',activityKey,JSON.stringify(ticketActivity));
}
function unreadBadges(ticketNo) {
  const entry=activity()[ticketNo];
  if (!entry) return '';
  return (entry.assigned?'<span class="ticket-unread">新工单</span>':'')
    +(entry.unread.length?'<span class="ticket-unread">未读 '+entry.unread.length+'</span>':'');
}
function showTicketAlert(title,detail,ticketNo,canOpen=true) {
  if (!alertStack) return;
  const id='ticket-alert-'+ ++alertId;
  alertStack.insertAdjacentHTML('afterbegin',`<article class="ticket-alert" id="${id}"><strong>${esc(title)}</strong><p>${esc(ticketNo)}${detail?' · '+esc(detail):''}</p><div class="actions">${canOpen?button('查看工单','open-ticket-alert',ticketNo,'primary'):''}${button('关闭','dismiss-ticket-alert')}</div></article>`);
  if (alertStack.childElementCount>4) alertStack.lastElementChild.remove();
}
function handleTicketEvent({type,ticketNo,data}) {
  if (!/^TK\d{1,19}$/.test(ticketNo)) return false;
  const history=activity();
  const entry=history[ticketNo]||{assigned:false,unread:[],read:[]};
  if (type==='TICKET_REPLY') {
    const replyId=data?.id==null?'':String(data.id);
    if (same(data?.operatorId,state.user.id)||entry.unread.includes(replyId)||entry.read.includes(replyId)) return false;
    if (replyId) entry.unread.push(replyId);
    history[ticketNo]=entry;
    saveActivity();
    showTicketAlert('收到新回复','',ticketNo);
    return true;
  }
  if (type==='TICKET_ASSIGNED'||type==='TICKET_REASSIGNED') {
    const support=state.user.role==='SUPPORT';
    const newlyAssigned=support&&same(data?.assigneeId,state.user.id);
    const transferredAway=support&&!newlyAssigned&&type==='TICKET_REASSIGNED';
    if (transferredAway) {
      entry.assigned=false;
      entry.unread=[];
    }
    if (newlyAssigned) entry.assigned=true;
    history[ticketNo]=entry;
    saveActivity();
    showTicketAlert(newlyAssigned?'你收到一个新工单':transferredAway?'工单已转交其他客服':'工单已分配客服',
      data?.assigneeNickname,ticketNo,!transferredAway);
    return true;
  }
  if (type==='TICKET_STATUS_CHANGED'||type==='TICKET_PRIORITY_CHANGED') {
    const priorityChange=type==='TICKET_PRIORITY_CHANGED';
    if (priorityChange && state.user.role==='USER') return false;
    showTicketAlert(priorityChange?'工单优先级已变更':'工单状态已变更',
      priorityChange?priorities[data?.priority]:statuses[data?.status],ticketNo);
    return true;
  }
  return false;
}
function prepareTicketReads({ticket,records}) {
  const history=activity();
  const entry=history[ticket.ticketNo]||{assigned:false,unread:[],read:[]};
  const seen=new Set([...entry.unread,...entry.read]);
  for (const record of records) {
    if (record.recordType!=='REPLY'||same(record.operatorId,state.user.id)||record.id==null) continue;
    const id=String(record.id);
    if (!seen.has(id)) {
      entry.unread.push(id);
      seen.add(id);
    }
  }
  if (document.visibilityState==='visible') entry.assigned=false;
  history[ticket.ticketNo]=entry;
  saveActivity();
}
function watchVisibleReplies(detail) {
  readObserver?.disconnect();
  if (!detail || document.visibilityState!=='visible' || typeof IntersectionObserver==='undefined') return;
  const history=document.querySelector('#messages');
  if (!history) return;
  const entry=activity()[detail.ticket.ticketNo];
  if (!entry?.unread.length) return;
  const sessionId=state.sessionId;
  readObserver=new IntersectionObserver((changes,observer)=>{
    if (state.sessionId!==sessionId||document.visibilityState!=='visible'||!history.isConnected) return;
    let changed=false;
    for (const {target,isIntersecting,intersectionRatio} of changes) {
      if (!isIntersecting || intersectionRatio<=0) continue;
      const index=entry.unread.indexOf(target.dataset.unreadReply);
      if (index<0) continue;
      entry.read.push(...entry.unread.splice(index,1));
      const label=target.querySelector('.reply-read-state');
      label.textContent='已读';
      label.classList.remove('is-unread');
      target.removeAttribute('data-unread-reply');
      observer.unobserve(target);
      changed=true;
    }
    if (changed) saveActivity();
  },{root:history,threshold:.01});
  history.querySelectorAll('[data-unread-reply]').forEach(node=>readObserver.observe(node));
}
function disclosureButton(action,expanded,controls,openLabel,closedLabel) {
  return `<button type="button" class="quiet-button" data-action="${action}" aria-controls="${controls}" aria-expanded="${expanded}">${expanded?openLabel:closedLabel}</button>`;
}
function frame(title,subtitle,content,extra='') {
  const u=state.user;
  const showSidebar=!state.sidebarCollapsed;
  const workspace=state.view==='ai'||state.view==='detail';
  return `<div class="shell${workspace?' conversation-workspace':''}${showSidebar?'':' sidebar-collapsed'}"><aside class="side" id="sidebar" ${showSidebar?'':'hidden'}><div class="brand"><span class="mark">AI</span> AI Service Desk</div><nav aria-label="主导航">${u.role==='USER'?button('服务会话','view','ai',state.view==='ai'?'current':''):''}${button(u.role==='USER'?'我的工单':u.role==='SUPPORT'?'负责的工单':'全部工单','view','tickets',state.view==='tickets'||state.view==='detail'?'current':'')}${button('个人设置','view','profile',state.view==='profile'?'current':'')}</nav><div class="account"><strong>${esc(u.nickname||u.username)}</strong><small>${esc(roles[u.role])}</small>${button('退出登录','logout')}</div></aside><main class="main"><header class="top"><div class="page-heading">${disclosureButton('toggle-sidebar',showSidebar,'sidebar','收起导航','展开导航')}<div><h1>${esc(title)}</h1>${subtitle?'<div class="muted">'+esc(subtitle)+'</div>':''}</div></div>${extra}</header><div id="view">${content}</div></main></div>`;
}
function listRows(data) {
  const last=Math.max(1,Math.ceil(data.total/10));
  const requester=state.user.role==='USER';
  const columns=requester
    ? ['工单号','负责客服','状态']
    : ['工单','状态','分类','优先级','负责人','创建时间'];
  const rows=data.records.map(t=>{
    const assignee=esc(t.assigneeNickname||'待分配');
    const link=button(requester?t.ticketNo:t.title,'detail',t.ticketNo);
    const number=requester?'':' <small>'+esc(t.ticketNo)+'</small>';
    const first=link+number+unreadBadges(t.ticketNo);
    const cells=requester
      ? [first,assignee,status(t.status)]
      : [first,status(t.status),esc(categories[t.category]),esc(priorities[t.priority]),assignee,date(t.createTime)];
    return '<tr>'+cells.map(cell=>'<td>'+cell+'</td>').join('')+'</tr>';
  }).join('');
  return `<div class="table"><table><thead><tr>${columns.map(label=>'<th scope="col">'+label+'</th>').join('')}</tr></thead><tbody>${rows}</tbody></table></div>${data.records.length?'':'<div class="empty">没有符合条件的工单</div>'}<div class="row pager"><small>共 ${esc(data.total)} 条 · 第 ${state.page} / ${last} 页</small><button type="button" data-action="page" data-value="${state.page-1}" ${state.page<=1?'disabled':''}>上一页</button><button type="button" data-action="page" data-value="${state.page+1}" ${state.page>=last?'disabled':''}>下一页</button></div>`;
}
async function getList() {
  const data=await request('/ticket/list?'+new URLSearchParams({...state.filters,page:state.page,pageSize:10}));
  if (state.page>1 && !data.records.length && data.total>0) {
    state.page=Math.ceil(data.total/10);
    return request('/ticket/list?'+new URLSearchParams({...state.filters,page:state.page,pageSize:10}));
  }
  return data;
}
function tickets(data) {
  const f=state.filters;
  const requester=state.user.role==='USER';
  const staffFilters=requester?'':`<input aria-label="标题关键词" name="title" placeholder="标题关键词" value="${esc(f.title)}"><select aria-label="分类" name="category">${option(categories,f.category,'全部分类')}</select><select aria-label="优先级" name="priority">${option(priorities,f.priority,'全部优先级')}</select>`;
  return frame('工单工作台','',`<details class="panel filter-panel" ${Object.keys(f).length?'open':''}><summary>筛选工单</summary><form class="filters" data-form="filters"><input aria-label="工单编号" name="ticketNo" placeholder="工单编号" value="${esc(f.ticketNo)}"><select aria-label="状态" name="status">${option(statuses,f.status,'全部状态')}</select>${staffFilters}<button class="primary">应用</button>${button('重置','reset')}</form></details><section class="panel" id="ticket-list">${listRows(data)}</section>`,requester?button('新建工单','create','','primary'):'');
}
function canReply(ticket) {
  return ticket?.status==='PROCESSING' && (
    same(ticket.userId,state.user.id) || same(ticket.assigneeId,state.user.id)
  );
}
function ticketActions(t) {
  const owner=same(t.userId,state.user.id);
  const assignee=same(t.assigneeId,state.user.id);
  const processing=t.status==='PROCESSING', pending=t.status==='PENDING', waiting=t.status==='WAITING_CONFIRMATION';
  const actions=[];
  if (processing&&assignee) actions.push(button('提交处理结果','ticket-action','resolve','primary'));
  if (waiting&&owner) actions.push(button('确认解决','ticket-action','confirm','primary'),button('退回继续处理','ticket-action','reject'));
  if ((pending||processing)&&owner) actions.push(button('取消工单','ticket-action','cancel','danger'));
  if (state.user.role==='ADMIN') {
    if (pending||processing) actions.push(button(pending?'分配客服':'转派客服','ticket-action','assign','primary'));
    if (pending||processing||waiting) actions.push(button('修改优先级','ticket-action','priority'));
  }
  return actions.length?`<div class="ticket-toolbar" role="group" aria-label="工单操作"><strong>工单操作</strong><div class="actions ticket-actions">${actions.join('')}</div></div>`:'';
}
function ticketHeader(t) {
  if (state.user.role==='USER') {
    return `<div class="ticket-summary" role="group" aria-label="工单信息"><span>工单号 <strong>${esc(t.ticketNo)}</strong></span><span>负责客服 <strong>${esc(t.assigneeNickname||'待分配')}</strong></span>${status(t.status)}</div>`;
  }
  return `<details class="ticket-info" data-ticket="${esc(t.ticketNo)}"><summary><span>工单详情</span><small>${esc(t.ticketNo)} · ${esc(t.assigneeNickname||'待分配')}</small>${status(t.status)}</summary><div class="ticket-info-body"><strong>${esc(t.title)}</strong><p class="prose">${esc(t.content)}</p><small>${esc(categories[t.category])} · ${esc(priorities[t.priority])}优先级 · 提交人 ${esc(t.userNickname||t.userId)} · ${date(t.createTime)}${t.finishTime?' · 结束于 '+date(t.finishTime):''}</small></div></details>`;
}
function chatNote(label,time,content) {
  return `<div class="chat-note"><div class="chat-note-label">${esc(label)}</div>${content?'<div class="prose">'+esc(content)+'</div>':''}${time?'<small>'+date(time)+'</small>':''}</div>`;
}
function ticketMessages({ticket:t,records},includeInitialMessage) {
  const messages=[];
  const unread=new Set(activity()[t.ticketNo]?.unread||[]);
  if (includeInitialMessage && t.content) {
    const mine=same(t.userId,state.user.id);
    messages.push(messageBubble(mine?'我':t.userNickname||'提交人',t.content,mine,t.createTime));
  }
  for (const r of records) {
    if (r.recordType==='CREATE') continue;
    if (r.recordType==='PRIORITY_CHANGE' && state.user.role==='USER') continue;
    if (r.recordType==='REPLY') {
      const mine=same(r.operatorId,state.user.id);
      const readStatus=mine||r.id==null?null:{id:String(r.id),unread:unread.has(String(r.id))};
      messages.push(messageBubble(mine?'我':r.operatorNickname||roles[r.operatorType]||'参与人',
        r.content,mine,r.createTime,r.operatorType==='SUPPORT'&&!mine,false,readStatus));
      continue;
    }
    if (r.recordType==='ASSIGN') {
      const name=r.newAssigneeNickname;
      const label=r.oldAssigneeId!=null
        ? (name?'已转由 '+name+' 继续处理':'客服已转派')
        : (name?name+' 已接入会话':'客服已接入会话');
      messages.push(chatNote(label,r.createTime));
      continue;
    }
    const label=r.newStatus?statuses[r.newStatus]:null;
    const action=r.recordType==='STATUS_CHANGE'&&label?label:events[r.recordType]||r.recordType;
    messages.push(chatNote(action,r.createTime,r.content));
  }
  return messages.join('');
}
function composer(kind,context,label,number='') {
  return `<details class="composer-disclosure" ${state.composerCollapsed?'':'open'}><summary><span>${esc(label)}</span><span class="composer-expand">展开输入</span><span class="composer-collapse">收起输入</span></summary><form class="composer" data-form="${kind}" data-context="${esc(context)}" data-ticket="${esc(number)}"><textarea name="content" rows="1" aria-label="${esc(label)}" title="Enter 发送，Shift + Enter 换行" placeholder="输入消息" required></textarea><button class="primary">发送</button><div class="error" role="alert"></div></form></details>`;
}
function ticketComposer(t) {
  if (canReply(t)) {
    const label=state.user.role==='SUPPORT'?'回复提交人':'回复人工客服';
    return composer('ticket-reply','ticket-'+t.ticketNo,label,t.ticketNo);
  }
  const hint={PENDING:'等待客服接入',WAITING_CONFIRMATION:'处理结果已提交，等待提交人确认',COMPLETED:'此工单已完成',CLOSED:'此工单已取消'};
  return `<p class="reply-hint">${esc(hint[t.status]||'当前账号可查看聊天记录')}</p>`;
}
function conversationPanel({title,subtitle,context,tools='',header='',messages,footer=''}) {
  return `<section class="conversation-panel"><div class="conversation-top"><header class="conversation-header"><div><h2>${esc(title)}</h2><small>${esc(subtitle)}</small></div>${tools?'<div class="actions">'+tools+'</div>':''}</header>${header}</div><div class="messages" id="messages" data-context="${esc(context)}" role="region" aria-label="对话消息" tabindex="0"><div class="message-stack" id="message-stack">${messages}</div></div>${footer?'<footer class="conversation-footer"><div class="conversation-lane">'+footer+'</div></footer>':''}</section>`;
}
function ticketContent(detail,handoff) {
  const t=detail.ticket;
  const requester=state.user.role==='USER';
  const prior=handoff?.messages ? aiHistory(handoff.messages,t.userNickname||'提交人') : '';
  const separator=prior?chatNote('已转人工客服'):'';
  const issue=handoff?.unavailable?chatNote('暂时无法查看转接前的 AI 消息'):'';
  return conversationPanel({
    title:requester?'人工支持':t.title,subtitle:requester?'':t.assigneeNickname?'客服 '+t.assigneeNickname:'人工工单',context:t.ticketNo,
    header:ticketActions(t)+ticketHeader(t),
    messages:prior+separator+issue+(ticketMessages(detail,!requester&&!prior)||'<div class="empty">暂无工单消息</div>'),
    footer:ticketComposer(t)
  });
}
function profile() {
  const u=state.user;
  return frame('个人设置',u.username+' · '+roles[u.role],`<div class="settings-grid"><section class="panel"><h2>个人资料</h2><form class="stack" data-form="profile"><label>昵称<input name="nickname" maxlength="50" value="${esc(u.nickname)}"></label><label>手机号<input name="phone" type="tel" pattern="1[3-9][0-9]{9}" value="${esc(u.phone)}"></label><div class="error" role="alert"></div><button class="primary">保存资料</button></form></section><section class="panel"><h2>修改密码</h2><form class="stack" data-form="password"><label>新密码<input name="password" type="password" autocomplete="new-password" required minlength="8"></label><label>确认新密码<input name="confirm" type="password" autocomplete="new-password" required minlength="8"></label><div class="error" role="alert"></div><button>更新密码</button></form></section></div>`);
}
function linksKey() { return 'desk-links:'+state.user.id; }
function remember(id,no) {
  const key=linksKey();
  const links=JSON.parse(readStorage('localStorage',key)||'{}');
  links[id]=[...new Set([...(links[id]||[]),no])];
  writeStorage('localStorage',key,JSON.stringify(links));
}
async function linkedTickets(id) {
  const remembered=JSON.parse(readStorage('localStorage',linksKey())||'{}')[id]||[];
  const linked=new Set();
  let page=1,total;
  do {
    const result=await request('/ticket/list?'+new URLSearchParams({page,pageSize:50}));
    total=result.total;
    result.records.filter(t=>same(t.sourceConversationId,id)).forEach(t=>linked.add(t.ticketNo));
    if (!result.records.length) break;
    page++;
  } while((page-1)*50<total);
  return [...new Set([...linked,...remembered])];
}
function inlineMarkdown(text) {
  const pattern=/\\([\\`*_~\[\]<>])|`([^`\n]+)`|\*\*([^*\n]+)\*\*|__([^_\n]+)__|\*([^*\n]+)\*|~~([^~\n]+)~~|\[([^\]\n]+)\]\((https?:\/\/[^\s)]+)\)/gi;
  let html='',end=0;
  for (const match of text.matchAll(pattern)) {
    const [raw,literal,code,bold,boldAlt,italic,strike,label,link]=match;
    html+=esc(text.slice(end,match.index));
    if (literal) html+=esc(literal);
    else if (code) html+='<code>'+esc(code)+'</code>';
    else if (bold||boldAlt) html+='<strong>'+esc(bold||boldAlt)+'</strong>';
    else if (italic) html+='<em>'+esc(italic)+'</em>';
    else if (strike) html+='<del>'+esc(strike)+'</del>';
    else html+='<a href="'+esc(link)+'" target="_blank" rel="noopener noreferrer">'+esc(label)+'</a>';
    end=match.index+raw.length;
  }
  return html+esc(text.slice(end));
}
function renderMarkdown(content) {
  // Render only known Markdown constructs. Raw HTML is always escaped.
  const blocks=[];
  const lines=String(content??'').replace(/\r\n?/g,'\n').split('\n');
  const fencePattern=/^\s*(`{3,}|~{3,})([^\s`~]*)\s*$/;
  const headingPattern=/^\s{0,3}(#{1,6})\s+(.+?)\s*#*\s*$/;
  const listPattern=/^[ \t]*([-*+]|\d{1,9}[.)])\s+(.*)$/;
  const quotePattern=/^\s{0,3}>\s?(.*)$/;
  const rulePattern=/^\s{0,3}(?:([-*_])\s*)\1\s*\1(?:\s*\1)*\s*$/;
  const startsBlock=line=>!line.trim()||[fencePattern,headingPattern,listPattern,quotePattern,rulePattern].some(pattern=>pattern.test(line));
  let i=0;
  while (i<lines.length) {
    const line=lines[i++];
    if (!line.trim()) continue;
    const fence=line.match(fencePattern);
    if (fence) {
      const code=[];
      while (i<lines.length) {
        const next=lines[i++];
        const marker=next.match(fencePattern);
        if (marker && !marker[2] && marker[1][0]===fence[1][0] && marker[1].length>=fence[1].length) break;
        code.push(next);
      }
      blocks.push('<pre><code>'+esc(code.join('\n'))+'</code></pre>');
      continue;
    }
    const heading=line.match(headingPattern);
    if (heading) {
      const tag='h'+Math.min(heading[1].length+2,6);
      blocks.push('<'+tag+'>'+inlineMarkdown(heading[2])+'</'+tag+'>');
      continue;
    }
    if (rulePattern.test(line)) {
      blocks.push('<hr>');
      continue;
    }
    const item=line.match(listPattern);
    if (item) {
      const ordered=/^\d/.test(item[1]);
      const tag=ordered?'ol':'ul';
      const start=ordered?' start="'+parseInt(item[1],10)+'"':'';
      const items=[item[2]];
      while (i<lines.length) {
        const next=lines[i].match(listPattern);
        if (!next || /^\d/.test(next[1])!==ordered) break;
        items.push(next[2]);
        i++;
      }
      blocks.push('<'+tag+start+'>'+items.map(value=>'<li>'+inlineMarkdown(value)+'</li>').join('')+'</'+tag+'>');
      continue;
    }
    const quote=line.match(quotePattern);
    if (quote) {
      const quoted=[quote[1]];
      while (i<lines.length && quotePattern.test(lines[i])) quoted.push(lines[i++].match(quotePattern)[1]);
      blocks.push('<blockquote>'+quoted.map(inlineMarkdown).join('<br>')+'</blockquote>');
      continue;
    }
    const paragraph=[line];
    while (i<lines.length && !startsBlock(lines[i])) paragraph.push(lines[i++]);
    blocks.push('<p>'+paragraph.map(inlineMarkdown).join('<br>')+'</p>');
  }
  return blocks.join('');
}
function messageBubble(who,content,mine,time,staff=false,markdown=false,readStatus=null) {
  const body=markdown?renderMarkdown(content):esc(content);
  const marker=readStatus?`<span class="reply-read-state${readStatus.unread?' is-unread':''}">${readStatus.unread?'未读':'已读'}</span>`:'';
  return `<article class="bubble ${mine?'user':staff?'staff':''}"${readStatus?.unread?' data-unread-reply="'+esc(readStatus.id)+'"':''}><div class="bubble-meta"><strong>${esc(who)}</strong>${time?'<time datetime="'+esc(time)+'">'+date(time)+'</time>':''}${marker}</div><div class="${markdown?'markdown':'prose'}">${body}</div></article>`;
}
function bubble(role,content,time) {
  return messageBubble(role==='USER'?'我':'AI 助手',content,role==='USER',time,false,role==='ASSISTANT');
}
function aiHistory(messages,submitter) {
  return messages.filter(m=>m.messageType==='TEXT'&&(m.role==='USER'||m.role==='ASSISTANT'))
    .map(m=>submitter&&m.role==='USER'
      ? messageBubble(submitter,m.content,false,m.createTime)
      : bubble(m.role,m.content,m.createTime)).join('');
}
async function handoffHistory(ticket) {
  if (ticket.sourceConversationId==null || state.user.role!=='SUPPORT' || !same(ticket.assigneeId,state.user.id)) return;
  try {
    const messages=await request(conversationPath(ticket.sourceConversationId)+'/messages');
    return Array.isArray(messages)?{messages}:{unavailable:true};
  } catch (error) {
    if (error.name==='AbortError') throw error;
    return {unavailable:true};
  }
}
async function conversationTicket(id,selected,knownDetail) {
  let linked=[];
  try {
    linked=await linkedTickets(id);
    if (selected && !linked.includes(selected)) linked.push(selected);
    const number=linked.includes(selected)?selected:linked[0];
    const detail=number
      ? (number===knownDetail?.ticket.ticketNo?knownDetail:await request(ticketPath(number)))
      : null;
    return {linked,number,detail};
  } catch {
    if (knownDetail) return {linked:[knownDetail.ticket.ticketNo],number:knownDetail.ticket.ticketNo,detail:knownDetail};
    return {linked,number:selected,error:'暂时无法加载人工工单。'};
  }
}
function ai(threads,current,messages,{linked=[],number,detail,error}={}) {
  const threadList=threads.map(t=>{
    const title=esc(t.title||'新会话');
    const active=same(t.id,current?.id);
    return `<button type="button" class="thread-row${active?' current':''}" data-action="thread" data-value="${esc(t.id)}" ${active?'aria-current="true"':''} title="${title}"><span>${title}</span>${t.status==='TRANSFERRED'?'<small>已转人工</small>':''}</button>`;
  }).join('')||'<p class="muted">暂无会话</p>';
  const navigation=(state.aiFromTickets?button('返回我的工单','back'):'')+button('新建会话','new-thread','','primary');
  if (!current) {
    return frame('服务会话','','<section class="conversation-empty empty">创建新会话开始咨询</section>','<div class="actions">'+navigation+'</div>');
  }
  const t=detail?.ticket;
  const transferred=current.status==='TRANSFERRED';
  const aiMessages=aiHistory(messages);
  const humanMessages=t
    ? chatNote(t.status==='PENDING'?'已提交人工工单 · 等待客服接入':'人工客服')+ticketMessages(detail,false)
    : (transferred&&!error?chatNote('已转人工 · 暂无可见工单'):'');
  const picker=linked.length>1
    ? `<label class="ticket-picker">关联工单<select name="linkedTicket">${option(Object.fromEntries(linked.map(no=>[no,no])),number)}</select></label>`
    : '';
  const ticketInfo=t?ticketHeader(t):'';
  const issue=error?`<div class="ticket-load-error" role="status"><small>${esc(error)}</small>${button('重试','refresh')}</div>`:'';
  const useHuman=t&&(transferred||canReply(t));
  const input=useHuman?ticketComposer(t):transferred?'':composer('chat','ai-'+current.id,'发给 AI 助手');
  const panel=conversationPanel({
    title:current.title||'新会话',subtitle:useHuman||transferred?'人工支持':t?.status==='PENDING'?'AI 助手 · 等待客服接入':'AI 助手',
    context:'ai-'+current.id+(number?'-'+number:''),
    tools:button('删除会话','delete-thread','','danger quiet-button'),
    header:(t?ticketActions(t):'')+picker+ticketInfo+issue,
    messages:(aiMessages+humanMessages)||'<div class="empty">发送一条消息开始咨询</div>',
    footer:input
  });
  const showHistory=!state.historyCollapsed;
  const controls='<div class="actions">'+disclosureButton('toggle-history',showHistory,'thread-history','收起历史','展开历史')+navigation+'</div>';
  return frame('服务会话','',`<div class="conversation-grid${showHistory?'':' history-collapsed'}"><aside class="threads" id="thread-history" ${showHistory?'':'hidden'}><div class="history-heading"><h2>会话历史</h2>${button('收起','collapse-history','','quiet-button')}</div><div class="thread-list">${threadList}</div></aside>${panel}</div>`,controls);
}
async function render({quiet=false,follow=false}={}) {
  if (!state.user) return;
  const stamp=++revision;
  let view=state.view;
  if (!quiet) app.innerHTML=frame('服务工作台','','<div class="panel" role="status">正在加载…</div>');
  let html, detail, threads;
  try {
    if (view==='tickets') {
      const data=await getList();
      if (stamp!==revision) return;
      if (quiet && document.querySelector('#ticket-list')) {
        document.querySelector('#ticket-list').innerHTML=listRows(data);
        return;
      }
      html=tickets(data);
    }
    if (view==='detail') {
      detail=await request(ticketPath(state.ticket));
      if (stamp!==revision) return;
      const source=detail.ticket.sourceConversationId;
      if (source!=null && state.user.role==='USER' && same(detail.ticket.userId,state.user.id)) {
        // A ticket can outlive its source conversation.
        threads=await request('/ai/conversation/list').catch(()=>[]);
        if (stamp!==revision) return;
        if (threads.some(t=>same(t.id,source))) {
          state.view=view='ai';
          state.thread=source;
          state.linkedTicket=detail.ticket.ticketNo;
          state.aiFromTickets=true;
        }
      }
      if (view==='detail') {
        const handoff=await handoffHistory(detail.ticket);
        if (stamp!==revision) return;
        prepareTicketReads(detail);
        html=frame('工单会话',state.user.role==='USER'?'':detail.ticket.ticketNo,ticketContent(detail,handoff),button('返回工单列表','back'));
      }
    }
    if (view==='profile') html=profile();
    if (view==='ai') {
      threads??=await request('/ai/conversation/list');
      if (stamp!==revision) return;
      const current=threads.find(t=>same(t.id,state.thread))||threads[0];
      if (!same(state.thread,current?.id)) state.linkedTicket=null;
      state.thread=current?.id;
      const [messages,linked]=current ? await Promise.all([
        request(conversationPath(current.id)+'/messages'),
        conversationTicket(current.id,state.linkedTicket,detail)
      ]) : [[],{}];
      if (stamp!==revision) return;
      state.linkedTicket=linked.number;
      detail=linked.detail;
      if (detail) prepareTicketReads(detail);
      html=ai(threads,current,messages,linked);
    }
  } catch (error) {
    if (stamp!==revision) return;
    detail=null;
    html=frame('服务工作台','',`<div class="panel"><p class="error" role="alert">${esc(error.message)}</p>${button('重试','refresh')} ${view==='detail'||state.aiFromTickets?button('返回','back'):''}</div>`);
  }
  if (stamp!==revision) return;
  const previousInput=quiet?document.querySelector('.composer textarea'):null;
  const previousContext=previousInput?.form.dataset.context;
  const previousHistory=quiet?document.querySelector('#messages'):null;
  const previousInfo=quiet?document.querySelector('.ticket-info'):null;
  const historyOffset=quiet?document.querySelector('.thread-list')?.scrollTop:null;
  const inputHadFocus=previousInput===document.activeElement;
  state.detail=detail;
  app.innerHTML=html;
  const composer=document.querySelector('.composer textarea');
  if (previousInput && composer && composer.form.dataset.context===previousContext) {
    composer.value=previousInput.value;
    if (inputHadFocus) {
      composer.focus({preventScroll:true});
      composer.setSelectionRange(previousInput.selectionStart,previousInput.selectionEnd);
    }
  }
  const history=document.querySelector('#messages');
  if (history) {
    const sameHistory=history.dataset.context===previousHistory?.dataset.context;
    const nearEnd=sameHistory && previousHistory.scrollHeight-previousHistory.scrollTop-previousHistory.clientHeight<64;
    history.scrollTop=!sameHistory||nearEnd||follow?history.scrollHeight:previousHistory.scrollTop;
  }
  const info=document.querySelector('.ticket-info');
  if (info && previousInfo?.open && info.dataset.ticket===previousInfo.dataset.ticket) info.open=true;
  const historyList=document.querySelector('.thread-list');
  if (historyList && historyOffset) historyList.scrollTop=historyOffset;
  watchVisibleReplies(detail);
}
function scheduleRefresh() {
  clearTimeout(refreshTimer);
  refreshTimer=setTimeout(()=>{
    if (!state.user || state.view==='profile') return;
    if (chatRequest || modal.open || ticketReplies.has(state.detail?.ticket.ticketNo)) {
      refreshingAfterInteraction=true;
      return;
    }
    refreshingAfterInteraction=false;
    void render({quiet:true});
  },220);
}
function refreshIfDeferred() {
  if (refreshingAfterInteraction) scheduleRefresh();
}
function connect() {
  if (!state.token) return;
  const sessionId=state.sessionId;
  const token=state.token;
  const ws=new WebSocket((location.protocol==='https:'?'wss:':'ws:')+'//'+location.host+'/ws?'+new URLSearchParams({token}));
  socket=ws;
  const isCurrent=()=>socket===ws && state.sessionId===sessionId;
  ws.onopen=()=>{if (isCurrent()) scheduleRefresh();};
  ws.onmessage=event=>{
    if (!isCurrent()) return;
    let data;
    try { data=parseJson(event.data); } catch { return; }
    if (!state.user||!data||!handleTicketEvent(data)) return;
    if (state.view!=='detail'||state.ticket===data.ticketNo) scheduleRefresh();
  };
  ws.onclose=event=>{
    if (!isCurrent()||event.code===1000) return;
    reconnect=setTimeout(()=>{if (isCurrent()) connect();},10000);
  };
}
function openDialog(title,kind,fields,submit='确定') {
  modal.innerHTML=`<h2>${esc(title)}</h2><form class="stack" data-form="${kind}">${fields}<div class="error" role="alert"></div><div class="actions">${button('返回','close-modal')}<button class="primary">${esc(submit)}</button></div></form>`;
  modal.showModal();
}
const actionNames={resolve:'提交处理结果',confirm:'确认解决',reject:'退回继续处理',cancel:'取消工单',assign:'分配客服',priority:'修改优先级'};
async function actionDialog(action) {
  const ticket=state.detail?.ticket;
  if (!ticket) return;
  let fields='';
  if (action==='assign') {
    const support=await request('/user/support/list');
    if (state.view!=='detail'||state.ticket!==ticket.ticketNo) return;
    const options=Object.fromEntries(support.filter(u=>!same(u.id,ticket.assigneeId)).map(u=>[u.id,u.nickname||u.username]));
    if (!Object.keys(options).length) return toast('没有其他可分配的客服');
    fields='<label>客服<select name="assigneeId" required>'+option(options,'','请选择客服')+'</select></label>';
  }
  if (action==='priority') fields='<label>优先级<select required name="priority">'+option(Object.fromEntries(Object.entries(priorities).filter(([key])=>key!==ticket.priority)),'','请选择优先级')+'</select></label>';
  if (action==='resolve'||action==='reject') fields='<label>'+(action==='resolve'?'处理结果':'退回原因')+'<textarea name="content" required rows="4"></textarea></label>';
  if (action==='confirm') fields='<p>确认这个工单的问题已经解决？</p>';
  if (action==='cancel') fields='<p>取消工单后，当前处理流程将结束。</p>';
  openDialog(actionNames[action],'ticket-op',fields,actionNames[action]);
  modal.querySelector('form').dataset.operation=action;
  modal.querySelector('form').dataset.ticket=ticket.ticketNo;
}
app.addEventListener('change',event=>{
  if (event.target.name==='linkedTicket') {
    state.linkedTicket=event.target.value;
    void render();
  }
});
app.addEventListener('toggle',event=>{
  if (!event.target.matches('.composer-disclosure') || !event.target.isConnected) return;
  state.composerCollapsed=!event.target.open;
  writeStorage('localStorage','desk-composer-collapsed',String(state.composerCollapsed));
},true);
app.addEventListener('keydown',event=>{
  if (event.key!=='Enter' || event.shiftKey || event.isComposing || event.keyCode===229) return;
  if (!event.target.matches('.composer textarea')) return;
  event.preventDefault();
  const form=event.target.form;
  if (!event.repeat && !form.dataset.busy && event.target.value.trim()) form.requestSubmit();
});
function togglePanel(control,collapsedClass,preference,storageKey,openLabel,closedLabel) {
  const panel=document.getElementById(control.getAttribute('aria-controls'));
  if (!panel) return;
  const collapsed=!panel.hidden;
  panel.hidden=collapsed;
  panel.parentElement.classList.toggle(collapsedClass,collapsed);
  control.setAttribute('aria-expanded',String(!collapsed));
  control.textContent=collapsed?closedLabel:openLabel;
  state[preference]=collapsed;
  writeStorage('localStorage',storageKey,String(collapsed));
}
modal.addEventListener('close',refreshIfDeferred);
modal.addEventListener('cancel',event=>{
  if (modal.querySelector('button[type=submit]:disabled,button:not([type]):disabled')) event.preventDefault();
});
document.addEventListener('click',async event=>{
  const control=event.target.closest('[data-action]');
  if (!control || control.disabled) return;
  const {action,value}=control.dataset;
  if (action==='toggle-sidebar') return togglePanel(control,'sidebar-collapsed','sidebarCollapsed','desk-sidebar-collapsed','收起导航','展开导航');
  if (action==='toggle-history') return togglePanel(control,'history-collapsed','historyCollapsed','desk-history-collapsed','收起历史','展开历史');
  if (action==='collapse-history') {
    const toggle=document.querySelector('[data-action="toggle-history"]');
    toggle?.click();
    toggle?.focus();
    return;
  }
  control.disabled=true;
  try {
    if(action==='logout') logout();
    if(action==='restore-session') await start();
    if(action==='close-modal') modal.close();
    if(action==='view') {state.view=value;state.aiFromTickets=false;await render();}
    if(action==='back') {state.view='tickets';state.aiFromTickets=false;await render();}
    if(action==='refresh') await render();
    if(action==='dismiss-ticket-alert') control.closest('.ticket-alert')?.remove();
    if(action==='detail'||action==='open-ticket-alert') {
      if (action==='open-ticket-alert') control.closest('.ticket-alert')?.remove();
      state.ticket=value;state.view='detail';await render();
    }
    if(action==='page') {state.page=Number(value);await render();}
    if(action==='reset') {state.page=1;state.filters={};await render();}
    if(action==='thread'&&!same(state.thread,value)) {state.thread=value;state.linkedTicket=null;await render();}
    if(action==='create') openDialog('新建工单','create',`<label>标题<input name="title" maxlength="200" required></label><label>分类<select name="category" required>${option(categories,'','请选择分类')}</select></label><label>问题描述<textarea name="content" rows="5" required></textarea></label>`,'提交工单');
    if(action==='ticket-action') await actionDialog(value);
    if(action==='new-thread') {
      const id=await request('/ai/conversation',{method:'POST'});
      if (state.view==='ai') {state.thread=id;state.linkedTicket=null;await render();}
    }
    if(action==='delete-thread'&&!chatRequest) {
      openDialog('删除会话','delete-thread','<p>会话与其中的 AI 消息将永久删除。</p>','删除会话');
      modal.querySelector('form').dataset.id=state.thread;
    }
  } catch(error) {if (error.name!=='AbortError') toast(error.message);}
  finally { control.disabled=false; }
});
function required(value,label) {
  if (!value?.trim()) throw new Error('请输入'+label);
  return value.trim();
}
async function chat(form,data) {
  if (chatRequest) throw new Error('请等待当前回复完成');
  const content=required(data.content,'消息');
  const id=state.thread;
  const sessionId=state.sessionId;
  const path=conversationPath(id);
  const controller=new AbortController();
  chatRequest=controller;
  const history=document.querySelector('#messages');
  const stack=document.querySelector('#message-stack');
  stack.querySelector('.empty')?.remove();
  stack.insertAdjacentHTML('beforeend',bubble('USER',content)+bubble('ASSISTANT','正在回复…'));
  history.scrollTop=history.scrollHeight;
  form.elements.content.value='';
  try {
    const result=await request(path+'/chat',{method:'POST',body:{content},signal:controller.signal});
    if (state.sessionId!==sessionId) return;
    if (result.ticketNo && state.user) remember(id,result.ticketNo);
    if (result.ticketNo && state.view==='ai' && same(state.thread,id)) state.linkedTicket=result.ticketNo;
  } catch(error) {
    if(error.name!=='AbortError') toast(error.message);
  } finally {
    if (chatRequest===controller) chatRequest=null;
    if (state.sessionId===sessionId) {
      if (state.view==='ai' && same(state.thread,id)) await render({quiet:true,follow:true});
      refreshIfDeferred();
    }
  }
}
async function replyToTicket(form,data) {
  const number=form.dataset.ticket;
  if (ticketReplies.has(number)) return;
  const content=required(data.content,'回复内容');
  const sessionId=state.sessionId;
  ticketReplies.set(number,sessionId);
  try {
    await request(ticketPath(number)+'/reply',{method:'POST',body:{content}});
    if (state.sessionId!==sessionId) return;
    if (form.elements.content.value===data.content) form.elements.content.value='';
    if (form.isConnected) await render({quiet:true,follow:true});
  } finally {
    if (ticketReplies.get(number)===sessionId) {
      ticketReplies.delete(number);
      refreshIfDeferred();
    }
  }
}
document.addEventListener('submit',async event=>{
  const form=event.target;
  const kind=form.dataset.form;
  if (!kind) return;
  event.preventDefault();
  if (form.dataset.busy) return;
  form.dataset.busy='1';
  const data=Object.fromEntries(new FormData(form));
  const buttons=[...form.querySelectorAll('button')];
  buttons.forEach(button=>button.disabled=true);
  const errorBox=form.querySelector('.error');
  if(errorBox) errorBox.textContent='';
  try {
    if(kind==='login') {
      const result=await request('/user/login',{method:'POST',body:{username:data.username.trim(),password:data.password}});
      advanceSession();
      const sessionId=state.sessionId;
      saveToken(result.token);
      state.user=result.user;
      state.view=result.user.role==='USER'?'ai':'tickets';
      await render();
      if (state.sessionId===sessionId && state.user) connect();
    }
    if(kind==='filters') {
      state.filters=Object.fromEntries(Object.entries(data).map(([key,value])=>[key,value.trim()]).filter(([,value])=>value));
      state.page=1;
      await render();
    }
    if(kind==='profile') {
      const payload={};
      if(data.nickname.trim()!==(state.user.nickname||'')) payload.nickname=required(data.nickname,'昵称');
      if(data.phone.trim()!==(state.user.phone||'')) payload.phone=required(data.phone,'手机号');
      if(!Object.keys(payload).length) return toast('资料没有变化');
      await request('/user/me',{method:'PUT',body:payload});
      state.user=await request('/user/me');
      toast('资料已更新');await render();
    }
    if(kind==='password') {
      if(data.password!==data.confirm) throw new Error('两次密码输入不一致');
      if([...data.password].length<8||new TextEncoder().encode(data.password).length>72) throw new Error('密码至少 8 个字符，且 UTF-8 编码最多 72 字节');
      await request('/user/password',{method:'PUT',body:{password:data.password}});
      form.reset();toast('密码已更新');
    }
    if(kind==='create') {
      const no=await request('/ticket',{method:'POST',body:{title:required(data.title,'标题'),category:data.category,content:required(data.content,'问题描述')}});
      modal.close();state.ticket=no;state.view='detail';toast('工单已提交');await render();
    }
    if(kind==='ticket-op') {
      const operation=form.dataset.operation;
      let path=ticketPath(form.dataset.ticket)+'/'+operation;
      if(operation==='assign'||operation==='priority') path+='?'+new URLSearchParams(data);
      await request(path,{method:'PUT',body:data.content===undefined?undefined:{content:required(data.content,'内容')}});
      modal.close();toast('操作已保存');await render({quiet:true,follow:true});
    }
    if(kind==='delete-thread') {
      await request(conversationPath(form.dataset.id),{method:'DELETE'});
      modal.close();state.thread=null;state.linkedTicket=null;toast('会话已删除');await render();
    }
    if(kind==='chat') await chat(form,data);
    if(kind==='ticket-reply') await replyToTicket(form,data);
  } catch(error) {
    if (error.name==='AbortError') return;
    if(errorBox) errorBox.textContent=error.message;
    else toast(error.message);
  } finally {
    delete form.dataset.busy;
    buttons.forEach(button=>button.disabled=false);
  }
});
document.addEventListener('visibilitychange',()=>{if(document.visibilityState==='visible'&&state.user) scheduleRefresh();});
async function start() {
  if (location.protocol==='file:') return;
  if (!state.token) return login();
  const sessionId=state.sessionId;
  app.innerHTML='<main class="login" role="status">正在恢复登录…</main>';
  try {
    state.user=await request('/user/me');
    state.view=state.user.role==='USER'?'ai':'tickets';
    await render();if(state.sessionId===sessionId && state.user) connect();
  } catch(error) {
    if (state.sessionId!==sessionId || error.name==='AbortError') return;
    app.innerHTML=`<main class="login"><div><p class="error" role="alert">${esc(error.message)}</p><div class="actions">${button('重试','restore-session','','primary')}${button('退出登录','logout')}</div></div></main>`;
  }
}
void start();
