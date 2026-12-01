<script setup>
import { onMounted, ref } from 'vue'
import { api, post } from './api'
const props = defineProps({ orderId: Number })
const rating = ref(0), comment = ref(''), saved = ref(false), error = ref(''), busy = ref(false)
onMounted(async () => { try { const data = await api(`/deliveries/api/deliveries/${props.orderId}/review`); rating.value = data.rating; comment.value = data.comment; saved.value = data.rating > 0 } catch (e) { error.value = e.message } })
async function save() { busy.value = true; error.value = ''; try { await post(`/deliveries/api/deliveries/${props.orderId}/review`, { rating: rating.value, comment: comment.value }); saved.value = true } catch (e) { error.value = e.message } finally { busy.value = false } }
</script>
<template><article class="card review-form"><div><p class="eyebrow">ДОСТАВКА ЗАВЕРШЕНА</p><h3>Как всё прошло?</h3><p class="muted">Оценка и комментарий появятся на главной без номера заказа и имени аккаунта.</p></div><form @submit.prevent="save"><div class="rating-buttons" role="group" aria-label="Оценка доставки"><button v-for="star in 5" :key="star" type="button" :aria-label="star + ' из 5'" :aria-pressed="rating===star" :class="{chosen:rating>=star}" @click="rating=star;saved=false">★</button></div><label>Комментарий<input v-model="comment" maxlength="500" placeholder="Что понравилось или что улучшить" @input="saved=false"></label><p v-if="error" class="message error">{{error}}</p><button class="primary small" :disabled="!rating || busy">{{busy?'Сохраняем…':saved?'✓ Оценка сохранена':'Оставить оценку'}}</button></form></article></template>
