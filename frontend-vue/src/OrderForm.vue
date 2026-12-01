<script setup>
import { computed,reactive,ref,watch,onBeforeUnmount } from 'vue'
import MapBoard from './MapBoard.vue'
import { api,post,session,money,km,duration,transportLabels } from './api'
const emit=defineEmits(['created'])
const countries=[['russia','Россия'],['belarus','Беларусь'],['kazakhstan','Казахстан'],['armenia','Армения'],['kyrgyzstan','Кыргызстан'],['germany','Германия'],['france','Франция'],['italy','Италия'],['spain','Испания'],['poland','Польша'],['netherlands','Нидерланды'],['belgium','Бельгия'],['czechia','Чехия'],['serbia','Сербия'],['turkey','Турция']]
const form=reactive({fromCountry:'russia',fromAddress:'',fromLatitude:null,fromLongitude:null,toCountry:'russia',toAddress:'',toLatitude:null,toLongitude:null,cargoType:'Посылка',weightKg:25,lengthCm:45,widthCm:35,heightCm:30,urgent:false,careful:false,promoCode:''})
const suggestions=reactive({from:[],to:[]}),searching=ref(''),pickMode=ref(''),quote=ref(null),calculating=ref(false),busy=ref(false),error=ref('')
const ready=computed(()=>['from','to'].every(f=>form[f+'Address']&&Number.isFinite(form[f+'Latitude'])&&Number.isFinite(form[f+'Longitude']))&&['weightKg','lengthCm','widthCm','heightCm'].every(f=>Number.isFinite(form[f])&&form[f]>0))
const draft=computed(()=>({...form,id:-1}))
const currentStep=computed(()=>{
  if(!['from','to'].every(f=>Number.isFinite(form[f+'Latitude'])&&Number.isFinite(form[f+'Longitude'])))return 1
  if(!['weightKg','lengthCm','widthCm','heightCm'].every(f=>Number.isFinite(form[f])&&form[f]>0))return 2
  return 3
})
let timer,sequence=0,alive=true
function invalidate(field){form[field+'Latitude']=null;form[field+'Longitude']=null;suggestions[field]=[]}
async function search(field){searching.value=field;error.value='';try{suggestions[field]=await api(`/deliveries/api/geo/search?q=${encodeURIComponent(form[field+'Address'])}&country=${form[field+'Country']}`);if(!suggestions[field].length)error.value='Адрес не найден. Уточните запрос или выберите точку на карте.'}catch(e){error.value=e.message}finally{searching.value=''}}
function choose(field,item){form[field+'Address']=item.display_name;form[field+'Latitude']=Number(item.latitude);form[field+'Longitude']=Number(item.longitude);suggestions[field]=[];pickMode.value=''}
function pick(value){if(value.latitude<35||value.latitude>72||value.longitude< -15||value.longitude>90){error.value='Выберите точку в зоне доставки Европы и СНГ';return}const field=value.field;form[field+'Latitude']=value.latitude;form[field+'Longitude']=value.longitude;form[field+'Address']=`Точка на карте ${value.latitude.toFixed(5)}, ${value.longitude.toFixed(5)}`;pickMode.value='';error.value=''}
async function demo(number){try{const addresses=await api('/deliveries/api/geo/demo-addresses');form.fromCountry='russia';form.toCountry='russia';choose('from',addresses[number]);choose('to',addresses[number+2])}catch(e){error.value=e.message}}
async function calculate(){if(!ready.value)return;const request=++sequence;calculating.value=true;error.value='';try{const value=await post('/deliveries/api/deliveries/quote',{...form,userId:session.value.id});if(alive&&request===sequence)quote.value=value}catch(e){if(alive&&request===sequence){quote.value=null;error.value=e.message}}finally{if(request===sequence)calculating.value=false}}
watch(form,()=>{quote.value=null;sequence++;clearTimeout(timer);calculating.value=false;if(ready.value)timer=setTimeout(calculate,700)},{deep:true})
async function create(){if(!ready.value){error.value='Подтвердите оба адреса выбором из поиска или на карте';return}busy.value=true;error.value='';try{const order=await post('/deliveries/api/deliveries',{...form,userId:session.value.id});emit('created',order)}catch(e){error.value=e.message}finally{busy.value=false}}
onBeforeUnmount(()=>{alive=false;sequence++;clearTimeout(timer)})
</script>
<template>
<section class="page">
<header class="section-heading">
<div>
<p class="eyebrow">Новое отправление</p>
<h2>Куда отправим груз?</h2>
<p>Выберите реальные точки. Стоимость и маршрут рассчитываются сервером.</p>
</div>
<div class="row wrap">
<button class="outline" @click="demo(0)">Пример: посылка</button>
<button class="outline" @click="demo(1)">Пример: попутный груз</button>
</div>
</header>
<div class="checkout-layout">
<form class="card order-form" @submit.prevent="create">
<ol class="order-steps" aria-label="Шаги оформления">
<li :class="{active:currentStep===1,done:currentStep>1}"><b>1</b><span>Маршрут</span></li>
<li :class="{active:currentStep===2,done:currentStep>2}"><b>2</b><span>Груз</span></li>
<li :class="{active:currentStep===3}"><b>3</b><span>Условия</span></li>
</ol>
<fieldset>
<legend>Маршрут</legend>
<div class="grid two">
<div v-for="field in ['from','to']" :key="field">
<label>{{field==='from'?'Страна отправления':'Страна получения'}}
<select v-model="form[field+'Country']" @change="invalidate(field)">
<option v-for="[value,label] in countries" :key="value" :value="value">{{label}}</option>
</select>
</label>
<label>{{field==='from'?'Адрес отправления':'Адрес получения'}}
<input v-model.trim="form[field+'Address']" required maxlength="800" placeholder="Город, улица, дом" @input="invalidate(field)">
</label>
<div class="row wrap address-actions">
<button type="button" class="outline" :disabled="searching===field||form[field+'Address'].length<3" @click="search(field)">{{searching===field?'Ищем…':'Найти адрес'}}</button>
<button type="button" class="text-button" @click="pickMode=pickMode===field?'':field">{{pickMode===field?'Отменить выбор':'Выбрать на карте'}}</button>
</div>
<div v-if="suggestions[field].length" class="address-suggestions">
<button v-for="(item,index) in suggestions[field]" :key="index" type="button" @click="choose(field,item)">{{item.display_name}}</button>
</div>
<small :class="Number.isFinite(form[field+'Latitude'])?'coordinate-ok':'muted'">{{Number.isFinite(form[field+'Latitude'])?'✓ Координаты подтверждены':'Выберите результат поиска или точку на карте'}}</small>
</div>
</div>
</fieldset>
<fieldset>
<legend>Груз</legend>
<div class="grid two">
<label>Что везём<input v-model.trim="form.cargoType" required maxlength="100"></label>
<label>Вес, кг<input v-model.number="form.weightKg" type="number" min="0.1" max="1500" step="0.1" required></label>
</div>
<div class="grid three">
<label>Длина, см<input v-model.number="form.lengthCm" type="number" min="1" max="400" required></label>
<label>Ширина, см<input v-model.number="form.widthCm" type="number" min="1" max="300" required></label>
<label>Высота, см<input v-model.number="form.heightCm" type="number" min="1" max="300" required></label>
</div>
</fieldset>
<fieldset>
<legend>Условия</legend>
<div class="grid two">
<label class="checkbox"><input v-model="form.urgent" type="checkbox">Срочная доставка</label>
<label class="checkbox"><input v-model="form.careful" type="checkbox">Бережная перевозка</label>
</div>
<label>Промокод<input v-model.trim="form.promoCode" maxlength="30" placeholder="SEVER10 · FIRST300 · CARGO15"></label>
</fieldset>
<p v-if="error" class="message error" role="alert">{{error}}</p>
<button class="primary" :disabled="busy||calculating||!quote">{{busy?'Оформляем…':'Оформить доставку →'}}</button>
</form>
<aside class="checkout-aside">
<article class="card estimate">
<p class="eyebrow">Расчёт доставки</p>
<h2>{{calculating?'Считаем…':quote?money(quote.price):'Выберите адреса'}}</h2>
<template v-if="quote">
<dl class="facts">
<div><dt>Маршрут</dt><dd>{{km(quote.distanceMeters)}}</dd></div>
<div><dt>Время по дороге</dt><dd>{{duration(quote.durationSeconds)}}</dd></div>
<div><dt>Транспорт</dt><dd>{{transportLabels[quote.transport]}}</dd></div>
</dl>
<p class="muted">Время указано без ожидания курьера и остановок. До оформления цена предварительная.</p>
</template>
</article>
<MapBoard :focus-order="draft" :road="quote?.road" :pick-mode="pickMode" @pick="pick" compact/>
<p class="muted">Поиск запускается кнопкой «Найти адрес». Для маршрутов Москвы доступна сохранённая дорожная сеть.</p>
</aside>
</div>
</section>
</template>