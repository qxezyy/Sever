<script setup>
import { computed, reactive, ref, onMounted, onBeforeUnmount } from 'vue'
import { api, dateTime, transportLabels, polling } from './api'
const props = defineProps({ courier: Object })
const emit = defineEmits(['updated'])
const profile = ref(null), stats = ref(null), reviews = ref([])
const error = ref(''), notice = ref(''), editing = ref(false), busy = ref(false)
const draft = reactive({ bio: '', avatarDataUrl: null })

async function load() {
  const [p, s, r] = await Promise.allSettled([
    api('/couriers/api/couriers/me/profile'),
    api('/deliveries/api/couriers/me/stats'),
    api('/deliveries/api/couriers/me/reviews')
  ])
  if (p.status === 'fulfilled') profile.value = p.value
  if (s.status === 'fulfilled') stats.value = s.value
  if (r.status === 'fulfilled') reviews.value = r.value
  if (p.status === 'rejected') error.value = p.reason.message
}

function startEdit() {
  if (!profile.value) return
  draft.bio = profile.value.bio || ''
  draft.avatarDataUrl = profile.value.avatarDataUrl
  error.value = ''; notice.value = ''
  editing.value = true
}
function pickAvatar(event) {
  const file = event.target.files?.[0]; if (!file) return
  if (!['image/jpeg','image/png'].includes(file.type)) { error.value = 'Только JPEG или PNG'; return }
  if (file.size > 300_000) { error.value = 'Файл больше 300 КБ'; return }
  const reader = new FileReader()
  reader.onload = () => { draft.avatarDataUrl = reader.result; error.value = '' }
  reader.readAsDataURL(file)
}
function removeAvatar() { draft.avatarDataUrl = null }

async function save() {
  busy.value = true; error.value = ''
  try {
    await api('/couriers/api/couriers/me/profile', {
      method: 'PATCH',
      body: JSON.stringify({ bio: draft.bio, avatarDataUrl: draft.avatarDataUrl })
    })
    editing.value = false; notice.value = 'Профиль обновлён'
    await load(); emit('updated')
  } catch (e) { error.value = e.message } finally { busy.value = false }
}

let stop
onMounted(() => { load(); stop = polling(load, 15000) })
onBeforeUnmount(() => stop?.())
</script>

<template>
  <section class="courier-profile">
    <p v-if="error" class="message error" role="alert">{{error}}</p>
    <p v-if="notice" class="message success">{{notice}}</p>

    <article v-if="profile" class="profile-card card">
      <header class="profile-head">
        <div class="profile-avatar">
          <img v-if="profile.avatarDataUrl" :src="profile.avatarDataUrl" :alt="profile.name">
          <span v-else>{{ profile.name?.slice(0,1) }}</span>
        </div>
        <div class="profile-info">
          <h2>{{ profile.name }} {{ profile.lastName }}</h2>
          <p class="muted">{{ profile.vehicleModel }} · {{ profile.vehiclePlate }}</p>
          <p class="muted">
            {{ transportLabels[profile.transport] }} · до {{ profile.capacityKg }} кг
            <span v-if="profile.joinedAt"> · в команде с {{ dateTime(profile.joinedAt) }}</span>
          </p>
        </div>
        <button class="outline" @click="startEdit">Редактировать</button>
      </header>
      <p v-if="profile.bio" class="profile-bio">{{ profile.bio }}</p>
      <p v-else class="muted">Коротко о себе — не заполнено. Добавьте пару слов о вашем опыте.</p>
      <div v-if="stats" class="profile-stats">
        <div><b>{{ stats.completedTrips }}</b><span>рейсов завершено</span></div>
        <div><b>{{ stats.deliveredOrders }}</b><span>заказов доставлено</span></div>
        <div><b>{{ Number(stats.totalKm).toFixed(1) }} км</b><span>пройдено</span></div>
        <div><b>{{ stats.reviewCount ? Number(stats.avgRating).toFixed(1) + ' ★' : '—' }}</b><span>{{ stats.reviewCount || 0 }} отзывов</span></div>
      </div>
    </article>

    <article v-if="reviews.length" class="card">
      <h3>Последние отзывы</h3>
      <ul class="profile-reviews">
        <li v-for="(r, i) in reviews" :key="i">
          <span class="review-stars">{{ '★'.repeat(r.rating) }}{{ '☆'.repeat(5 - r.rating) }}</span>
          <p>{{ r.comment || 'Без комментария' }}</p>
          <small>{{ dateTime(r.createdAt) }}</small>
        </li>
      </ul>
    </article>

    <div v-if="editing" class="modal-backdrop" @click.self="editing=false">
      <div class="modal" role="dialog" aria-modal="true" aria-label="Редактировать профиль">
        <header class="section-heading" style="margin-bottom:18px"><h2>Редактировать профиль</h2></header>
        <div class="profile-avatar-preview">
          <img v-if="draft.avatarDataUrl" :src="draft.avatarDataUrl" alt="Новый аватар">
          <span v-else>Нет аватара</span>
          <div class="profile-avatar-actions">
            <label class="outline upload-button">Загрузить фото<input type="file" accept="image/jpeg,image/png" @change="pickAvatar"></label>
            <button v-if="draft.avatarDataUrl" type="button" class="text-button danger" @click="removeAvatar">Удалить</button>
          </div>
          <small class="muted">JPEG или PNG, до 300 КБ</small>
        </div>
        <label>О себе
          <textarea v-model="draft.bio" maxlength="500" rows="4" placeholder="Опыт, специализация, языки"></textarea>
        </label>
        <p v-if="error" class="message error">{{error}}</p>
        <div class="row wrap" style="margin-top:16px">
          <button class="primary" :disabled="busy" @click="save">{{ busy ? 'Сохраняем…' : 'Сохранить' }}</button>
          <button class="outline" :disabled="busy" @click="editing=false">Отмена</button>
        </div>
      </div>
    </div>
  </section>
</template>