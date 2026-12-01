<script setup>
import { ref,onMounted,onBeforeUnmount,computed } from 'vue'
import { api,post,session,dateTime,polling } from './api'
const messages=ref([]),selected=ref(session.value?.role==='ADMIN'?null:session.value?.id),text=ref(''),error=ref(''),busy=ref(false)
const admin=computed(()=>session.value?.role==='ADMIN')
const threads=computed(()=>[...new Set(messages.value.map(m=>m.userId))].map(id=>({id,last:messages.value.filter(m=>m.userId===id).at(-1)})))
const visible=computed(()=>messages.value.filter(m=>m.userId===selected.value))
async function load(){try{messages.value=await api(admin.value?'/users/api/support':`/users/api/support/${session.value.id}`);if(admin.value&&!selected.value&&threads.value.length)selected.value=threads.value[0].id;error.value=''}catch(e){error.value=e.message}}
async function send(){if(!text.value.trim()||!selected.value||busy.value)return;busy.value=true;try{await post('/users/api/support',{userId:selected.value,text:text.value.trim()});text.value='';await load()}catch(e){error.value=e.message}finally{busy.value=false}}
let stop;onMounted(()=>stop=polling(load,3000));onBeforeUnmount(()=>stop?.())
</script>
<template><section class="support-layout"><aside v-if="admin" class="card thread-list"><h3>Обращения</h3><button v-for="thread in threads" :key="thread.id" :class="{selected:selected===thread.id}" @click="selected=thread.id"><b>Клиент №{{thread.id}}</b><small>{{thread.last.text}}</small></button><p v-if="!threads.length" class="muted">Новых обращений нет.</p></aside><article class="card chat"><h3>{{admin?'Переписка с клиентом':'Поддержка доставки'}}</h3><p v-if="error" class="message error">{{error}}</p><div class="chat-messages" aria-live="polite"><p v-if="!visible.length" class="muted">{{admin?'Выберите обращение клиента.':'Опишите вопрос. Диспетчер увидит сообщение в своём кабинете.'}}</p><div v-for="message in visible" :key="message.id" :class="['chat-message',{mine:message.role===session.role}]"><small>{{message.author}} · {{dateTime(message.createdAt)}}</small><p>{{message.text}}</p></div></div><form v-if="selected" class="chat-compose" @submit.prevent="send"><input v-model="text" required maxlength="2000" placeholder="Ваше сообщение" aria-label="Сообщение"><button class="primary" :disabled="busy">Отправить</button></form></article></section></template>
