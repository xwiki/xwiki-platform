<!--
  See the NOTICE file distributed with this work for additional
  information regarding copyright ownership.

  This is free software; you can redistribute it and/or modify it
  under the terms of the GNU Lesser General Public License as
  published by the Free Software Foundation; either version 2.1 of
  the License, or (at your option) any later version.

  This software is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
  Lesser General Public License for more details.

  You should have received a copy of the GNU Lesser General Public
  License along with this software; if not, write to the Free
  Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
  02110-1301 USA, or see the FSF site: http://www.fsf.org.
-->

<!--
  The LivedataLayout component is used to display formatted data to the user.

  There are several layout, which are defined by their unique id.
  They should follow the path and naming convention:
  ./<layoutid>/Layout<layoutid>.vue

  The LivedataLayout component directly handle for us the choice of
  which layout to use, based on the Logic `currentLayoutId` property,
  and dynamically import this layout component and mount it at runtime.
  If the layout can't be found, or there was an loading error,
  then it falls back to the default one
  (specified by the `defaultLayout` property in the Livedata configuration).
-->
<template>
  <div class="livedata-layout">
    <p
      class="livedata-layout-description"
      :id="descriptionId"
      v-if="hasDescription"
    >
      {{ description }}
    </p>

    <!--
      We are using the <keep-alive> tag in order to keep the layout mounted
      even when it is not displayed on the screen.
      This is a sort of caching, that avoid re-rendering the whole layout
      each time we switch back on it.
    -->
    <keep-alive>
      <div>
        <!-- This is where the specific filter component gets injected -->
        <component
          v-if="layoutComponent"
          :is="layoutComponent"
          :aria-describedby="hasDescription ? descriptionId : undefined"
        ></component>
      </div>
    </keep-alive>
  </div>
</template>

<script>
// We import explicitly the most used layout to avoid having to load it dynamically during the component rendering.
import { componentStore } from "@xwiki/platform-livedata-componentstore";
import { markRaw, useId } from "vue";

export default {
  name: "LivedataLayout",

  inject: ["logic"],

  props: {
    // The id of the layout to load
    layoutId: String,
  },

  setup() {
    // Fallback id of the description, used when the Live Data has no id. The id prefix is set per Live Data
    // application, so it is unique on the page.
    return { generatedDescriptionId: useId() };
  },

  data() {
    return {
      // The layout component
      // It is set to `undefined before it is resolved
      layoutComponent: undefined,
    };
  },

  computed: {
    data() {
      return this.logic.data;
    },
    description() {
      return this.data?.meta?.description;
    },
    hasDescription() {
      return this.description && this.description !== "";
    },
    descriptionId() {
      const id = this.logic.data.id;
      return id ? `${id}-description` : this.generatedDescriptionId;
    },
  },

  // On mounted and when the `layoutId` prop change,
  // try to load the layout corresponding to the layoutId
  // or the default one as fallback.
  //
  // Either way the "layoutLoaded" event is triggered on the logic, with {layoutId, previousLayoutId} plus:
  // * "component", the loaded layout component, when a layout could be displayed
  // * "error", the error that prevented it, when no layout could be displayed at all
  watch: {
    layoutId: {
      immediate: true,
      async handler(layoutId, previousLayoutId) {
        try {
          // Try to load layout
          const layoutComponent = await this.loadLayout(this.layoutId);
          // dispatch events
          this.logic.triggerEvent("layoutLoaded", {
            layoutId,
            previousLayoutId,
            component: layoutComponent,
          });
        } catch (err) {
          const defaultLayout = this.data.meta.defaultLayout;
          // Fall back on the default layout, unless it's the one that just failed or it isn't declared, in which
          // case changing the layout would be a no-op.
          const canFallBack =
            this.layoutId &&
            this.layoutId !== defaultLayout &&
            this.logic.getLayoutDescriptor(defaultLayout);
          if (canFallBack) {
            console.warn(err);
            this.logic.changeLayout(defaultLayout);
          } else {
            console.error(err);
            // There's no layout left to try, so report the failure to the listeners waiting for a layout,
            // instead of making them wait indefinitely.
            this.logic.triggerEvent("layoutLoaded", {
              layoutId,
              previousLayoutId,
              error: err,
            });
          }
        }
      },
    },
  },

  methods: {
    // Capitalize the given string
    capitalize(string) {
      string ??= "";
      return string[0].toUpperCase() + string.slice(1);
    },

    // Load the layout component corresponding to the given layoutId
    // On success, set `this.layoutComponent` to the retrieved component,
    // which automatically insert the component in the html
    async loadLayout(layoutId) {
      const component = await componentStore.load("layout", layoutId);
      if (!component) {
        throw new Error(`Unknown layout [${layoutId}]`);
      }
      this.layoutComponent = markRaw(component);
      return component;
    },
  },
};
</script>
